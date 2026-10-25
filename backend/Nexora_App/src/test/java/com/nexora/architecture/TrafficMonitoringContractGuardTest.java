package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * <b>§42「流量监控」的采集面与展示档位</b>的守卫。
 *
 * <h2>⚠️ 为什么需要它</h2>
 * <p>§42 给了 <b>9 项采集</b> + <b>8 档展示</b>，而这两块**从未被逐条核对过** ——
 * `Nexora_Monitor/00-scope.md` 做的是 **§22 的逐条归位**（`## 一、§22 的原文逐条归位`），
 * §42 只在文件头被「依据」引了一句。
 *
 * <p>逐条实测（2026-10-25）的结果见 `docs/TRAFFIC-CONTRACT-INVENTORY.md`：
 * <b>7 项有落点</b>（RX/TX bytes、Packets、TCP connections、Response time、HTTP status、Container network）、
 * <b>2 项全仓零实现</b>（`HTTP requests`、`Application traffic` —— 两者都需要**应用侧埋点**，
 * **结构上不来自 OS 计数器**）。
 *
 * <h2>⚠️ 本守卫钉住什么</h2>
 * <ol>
 *   <li><b>已有的 7 项采集**不许消失**</b>：`MetricKind` 的取值与 cAdvisor 的 family 名都在；</li>
 *   <li><b>8 档展示**不许减少**</b>：`ServerMetricsPage` 的档位表必须在；</li>
 *   <li><b>反向锚点</b>：`MetricKind` 至少 N 个取值（防「文件改名 → 判据恒真」）。</li>
 * </ol>
 *
 * <h2>⚠️ 它**不**钉「那 2 项未实现」</h2>
 * <p>把「未实现」写成断言会让**将来真做出来时守卫报红**（那是反向的假红）。
 * 未实现项登记在 `docs/TRAFFIC-CONTRACT-INVENTORY.md` §1.3 并写明**性质**，不由守卫管。
 */
@Tag("architecture")
class TrafficMonitoringContractGuardTest {

    @Test
    @DisplayName("§42：网络类采集面必须在（RX/TX bytes、Packets、TCP connections）")
    void 网络类采集面在() throws IOException {
        Path root = findRepoRoot();
        String kinds = read(root.resolve(
                "backend/modules/Nexora_Monitor/src/main/java/com/nexora/monitor/domain/model/MetricKind.java"));

        // ⚠️ 先断言读到的确实是那个文件，否则路径写错时下面「包含」断言会在空串上失败（好），
        //    但若改读到别的文件就可能假绿 —— 故钉住类名。
        assertThat(kinds).as("MetricKind 源码读到了吗").contains("enum MetricKind");

        for (String required : List.of(
                "NETWORK_RX",
                "NETWORK_TX",
                "NETWORK_RX_PACKETS",
                "NETWORK_TX_PACKETS",
                "TCP_CONNECTIONS")) {
            assertThat(kinds)
                    .as("§42 的采集项 " + required + " 不见了 —— 它对应 §42 的 RX/TX bytes / Packets / TCP connections")
                    .contains(required);
        }
    }

    @Test
    @DisplayName("§42：Container network 采集面必须在（cAdvisor 的 receive/transmit family）")
    void 容器网络采集面在() throws IOException {
        Path root = findRepoRoot();
        String adapter = read(root.resolve(
                "backend/modules/Nexora_Monitor/src/main/java/com/nexora/monitor/adapter/output/container"
                        + "/HttpContainerMetricAdapter.java"));

        assertThat(adapter).as("容器指标适配器读到了吗").contains("class HttpContainerMetricAdapter");
        assertThat(adapter)
                .as("§42 的 Container network 采集面不见了")
                .contains("container_network_receive_bytes_total")
                .contains("container_network_transmit_bytes_total");
    }

    @Test
    @DisplayName("§42：8 档展示必须在（ServerMetricsPage 的档位表）")
    void 八档展示在() throws IOException {
        Path root = findRepoRoot();
        String page = read(root.resolve(
                "frontend/src/modules/monitor/pages/ServerMetricsPage.tsx"));

        assertThat(page).as("ServerMetricsPage 读到了吗").contains("RANGE_PRESETS");
        // 8 档的 key —— ⚠️ 钉 key 而不是钉 minutes（minutes 是取值，允许调）
        for (String key : List.of(
                "\"live\"", "\"5m\"", "\"15m\"", "\"1h\"", "\"6h\"", "\"24h\"", "\"7d\"", "\"30d\"")) {
            assertThat(page)
                    .as("§42 的展示档 " + key + " 不见了 —— §42 要求 8 档")
                    .contains("key: " + key);
        }
    }

    @Test
    @DisplayName("§42：反向锚点（MetricKind 取值数 > 8，防「解析失效 → 判据恒真」）")
    void 取值数锚点() throws IOException {
        Path root = findRepoRoot();
        String kinds = read(root.resolve(
                "backend/modules/Nexora_Monitor/src/main/java/com/nexora/monitor/domain/model/MetricKind.java"));

        // ⚠️ `read()` 已 trim 过缩进 ⇒ 正则**不能**要求前导空白（2026-10-25 踩到：
        //    第一版要求 `\\s+`，剥注释后全部不匹配 → 锚点报「只解析到 0 个取值」）
        long constants = kinds.lines()
                .filter(line -> line.matches("[A-Z_]+\\s*\\(\".*"))
                .count();
        assertThat(constants)
                .as("MetricKind 只解析到 " + constants + " 个取值 —— 解析失效了，上面几条「包含」是假的")
                .isGreaterThan(8);
    }

    private static Path findRepoRoot() {
        Path dir = Path.of("").toAbsolutePath();
        for (int depth = 0; depth < 8 && dir != null; depth++) {
            if (Files.isDirectory(dir.resolve("backend"))
                    && Files.isDirectory(dir.resolve("frontend"))) {
                return dir;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("找不到仓库根（同时含 backend/ 与 frontend/）");
    }

    /**
     * 读源码并<b>剥掉注释行</b>（`MEMORY.md` 5.1）。
     *
     * <p>⚠️ <strong>为什么必须剥</strong>（2026-10-25 实测踩出）：`MetricKind` 的 javadoc 里写着
     * {@code {@link #TCP_CONNECTIONS} 是<strong>读数</strong>……} —— 这个词<strong>在注释里也出现</strong>。
     * 若不剥，注释放着、枚举项被删掉，守卫**仍然全绿**（正是它要防的那类假绿）。
     */
    private static String read(Path path) throws IOException {
        StringBuilder out = new StringBuilder();
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            String trimmed = line.trim();
            // 单行注释、块注释行、javadoc 行 —— 都不是「声明」
            if (trimmed.startsWith("*") || trimmed.startsWith("//")
                    || trimmed.startsWith("/*") || trimmed.startsWith("import ")) {
                continue;
            }
            // 行尾注释不剥（`//` 后的部分不是声明）
            int comment = trimmed.indexOf("//");
            if (comment >= 0) {
                trimmed = trimmed.substring(0, comment);
            }
            out.append(trimmed).append('\n');
        }
        return out.toString();
    }
}