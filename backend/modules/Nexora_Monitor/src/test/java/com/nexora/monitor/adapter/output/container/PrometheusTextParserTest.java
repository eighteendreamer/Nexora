package com.nexora.monitor.adapter.output.container;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link PrometheusTextParser} 的用例（{@code 09-test-plan} §3.8，用例 526–532）。
 *
 * <h2>⚠️ 固件全部按 <u>cAdvisor master 源码核实过的真实形状</u> 构造</h2>
 * <ul>
 *   <li>{@code name} 标签 = Docker 容器名（Prometheus 官方指南逐字确认）；</li>
 *   <li>{@code id} 标签 = cgroup 名（{@code /docker/<64hex>} 或 {@code docker-<64hex>.scope}）；</li>
 *   <li>{@code container_label_*} 前缀 + 非法字符替换为 {@code _}
 *       （{@code metrics/prometheus.go} 的 {@code ContainerLabelPrefix} + {@code sanitizeLabelName}）；</li>
 *   <li>重启次数是 {@code container_label_restartcount} <strong>标签</strong>且仅 &gt; 0 时存在
 *       （{@code docker/handler.go}；issue #3584）—— <strong>没有</strong> {@code container_restart_count} 指标；</li>
 *   <li>网络有 {@code interface} 维度、磁盘 IO 有 {@code device} 维度 → <strong>多序列</strong>；</li>
 *   <li>内存「无上限」是 int64 附近的哨兵值（实测口径：9223372036854771712）。</li>
 * </ul>
 */
@DisplayName("M12 cAdvisor 文本解析（PrometheusTextParser）")
class PrometheusTextParserTest {

    private static final String HEX_A = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    private static final String HEX_B = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

    /** 两个容器（web-1 / cache）+ 机器根 + 各种边界。 */
    private static final String FIXTURE = """
            # HELP container_cpu_usage_seconds_total Cumulative cpu time consumed
            # TYPE container_cpu_usage_seconds_total counter
            container_cpu_usage_seconds_total{id="/",name="/",image=""} 999.9
            container_cpu_usage_seconds_total{container_label_com_docker_compose_project="shop",id="/docker/%s",image="nginx:1.27",name="web-1"} 10.5
            container_cpu_usage_seconds_total{container_label_restartcount="3",id="/docker/%s",image="redis:7",name="cache"} 20.0
            container_memory_usage_bytes{id="/docker/%s",image="nginx:1.27",name="web-1"} 52428800
            container_memory_usage_bytes{id="/docker/%s",image="redis:7",name="cache"} 10485760
            container_spec_memory_limit_bytes{id="/docker/%s",image="nginx:1.27",name="web-1"} 9223372036854771712
            container_spec_memory_limit_bytes{id="/docker/%s",image="redis:7",name="cache"} 268435456
            container_network_receive_bytes_total{id="/docker/%s",image="nginx:1.27",name="web-1",interface="eth0"} 1000
            container_network_receive_bytes_total{id="/docker/%s",image="nginx:1.27",name="web-1",interface="eth1"} 500
            container_network_transmit_bytes_total{id="/docker/%s",image="nginx:1.27",name="web-1",interface="eth0"} 2000
            container_fs_reads_bytes_total{device="/dev/sda",id="/docker/%s",image="nginx:1.27",name="web-1"} 100
            container_fs_reads_bytes_total{device="/dev/sdb",id="/docker/%s",image="nginx:1.27",name="web-1"} 50
            container_cpu_usage_seconds_total{container_label_note="a,b}c",id="/user.slice/nohash",image="busybox",name="odd"} 1.0
            machine_cpu_cores 8
            """.formatted(
                    HEX_A, HEX_B,
                    HEX_A, HEX_B, HEX_A, HEX_B,
                    HEX_A, HEX_A, HEX_A, HEX_A, HEX_A);

    @Test
    @DisplayName("526 ⚠️ 只保留带 image 的容器序列 —— 机器根（id=\"/\"）被排除")
    void rootCgroupExcluded() {
        PrometheusTextParser.Scrape scrape = PrometheusTextParser.parse(FIXTURE);

        assertThat(scrape.containers().keySet()).containsExactly("web-1", "cache", "odd");
        assertThat(scrape.sawCadvisorFamily()).as("看到了 machine_* / container_*").isTrue();
    }

    @Test
    @DisplayName("527 容器 id 从 cgroup 名里提取 64 位十六进制；提取不到为 null")
    void containerIdExtractedFromCgroupName() {
        PrometheusTextParser.Scrape scrape = PrometheusTextParser.parse(FIXTURE);

        assertThat(scrape.containers().get("web-1").containerId()).isEqualTo(HEX_A);
        assertThat(scrape.containers().get("cache").containerId()).isEqualTo(HEX_B);
        assertThat(scrape.containers().get("odd").containerId()).as("无十六进制 → null").isNull();
    }

    @Test
    @DisplayName("528 ⚠️ 计数器的多序列按容器**求和**（多网卡 / 多设备）")
    void multiSeriesCountersAreSummed() {
        PrometheusTextParser.Scrape scrape = PrometheusTextParser.parse(FIXTURE);

        PrometheusTextParser.Series web = scrape.containers().get("web-1");
        assertThat(web.counter("container_network_receive_bytes_total")).isEqualTo(1500.0);
        assertThat(web.counter("container_fs_reads_bytes_total")).isEqualTo(150.0);
        assertThat(web.counter("container_cpu_usage_seconds_total")).isEqualTo(10.5);
    }

    @Test
    @DisplayName("529 重启次数：标签在 = 值；缺 = 0（真实值）；坏标签值 = 0（不炸）")
    void restartCountSemantics() {
        PrometheusTextParser.Scrape scrape = PrometheusTextParser.parse(FIXTURE);

        assertThat(scrape.containers().get("cache").restartCount()).isEqualTo(3);
        assertThat(scrape.containers().get("web-1").restartCount())
                .as("缺标签 = 0 次（不是「未知」）")
                .isZero();

        Map<String, PrometheusTextParser.Series> bad = PrometheusTextParser.parse("""
                container_memory_usage_bytes{container_label_restartcount="abc",image="x",name="y"} 1
                """).containers();
        assertThat(bad.get("y").restartCount()).as("坏值不炸，按 0").isZero();
    }

    @Test
    @DisplayName("530 内存：使用量原样；无上限哨兵 → null；正常上限 → 原值")
    void memorySemantics() {
        PrometheusTextParser.Scrape scrape = PrometheusTextParser.parse(FIXTURE);

        assertThat(scrape.containers().get("web-1").memoryUsedBytes()).isEqualTo(52428800L);
        assertThat(scrape.containers().get("web-1").memoryLimitBytes())
                .as("int64 哨兵 = 未设上限 → null")
                .isNull();
        assertThat(scrape.containers().get("cache").memoryLimitBytes()).isEqualTo(268435456L);
    }

    @Test
    @DisplayName("531 标签值里的转义与特殊字符不破坏后续解析（引号 / 逗号 / 花括号）")
    void escapesAndSpecialChars() {
        Map<String, PrometheusTextParser.Series> containers = PrometheusTextParser.parse("""
                container_cpu_usage_seconds_total{container_label_note="a,\\"b\\" c}d",id="/docker/%s",image="nginx:1.27",name="esc"} 1.5
                """.formatted(HEX_A)).containers();

        assertThat(containers).containsOnlyKeys("esc");
        assertThat(containers.get("esc").image()).as("转义后的标签后面还能解析出 image").isEqualTo("nginx:1.27");
        assertThat(containers.get("esc").counter("container_cpu_usage_seconds_total")).isNotNaN();
    }

    @Test
    @DisplayName("532 坏输入不炸：注释 / 空行 / NaN / 语法坏行全部跳过")
    void badInputIsSkipped() {
        PrometheusTextParser.Scrape scrape = PrometheusTextParser.parse("""
                # TYPE container_memory_usage_bytes gauge

                container_memory_usage_bytes{image="x",name="nan"} NaN
                container_memory_usage_bytes{image="x",name="ok"} 123
                this is not
                container_memory_usage_bytes{unclosed="1"
                """);

        assertThat(scrape.containers()).containsOnlyKeys("ok");
        assertThat(scrape.containers().get("ok").memoryUsedBytes()).isEqualTo(123L);
        assertThat(scrape.sawCadvisorFamily()).isTrue();
    }

    @Test
    @DisplayName("⚠️ 辅助：非 cAdvisor 文本（无 container_/machine_ 族）由 sawCadvisorFamily 识别")
    void nonCadvisorTextIsDetected() {
        assertThat(PrometheusTextParser.parse("<html>hello</html>").sawCadvisorFamily()).isFalse();
        assertThat(PrometheusTextParser.parse("# nothing here").sawCadvisorFamily()).isFalse();
    }
}
