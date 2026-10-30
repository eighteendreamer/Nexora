package com.nexora.monitor.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.domain.service.MetricCatalog;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import com.nexora.monitor.domain.model.AlertRule;
import com.nexora.monitor.domain.model.AlertSeverity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 领域不变式的用例（{@code 09-test-plan.md} 用例 331–345）。
 *
 * <h2>⚠️ 不变式的落点是<u>构造器</u>（唯一无法绕过的位置）</h2>
 * <p>因此本类的每一条都<strong>直接构造</strong>非法对象并断言抛异常 ——
 * 而不是去调某个「校验方法」（那等于承认有一条绕过校验的路，{@code MEMORY.md} 1.8）。
 */
class MonitorDomainInvariantsTest {

    private static final Instant NOW = Instant.parse("2026-10-11T04:05:00Z");
    private static final String OPERATOR = "tester";

    @Nested
    @DisplayName("AlertRule：PROBE 规则缺 probeId")
    class AlertRuleProbeBinding {

        @Test
        @DisplayName("⚠️ probeId 为 null → 领域错误（400），**不是** NPE（500）")
        void probeRuleWithoutProbeIdIsRejected() {
            // 2026-10-22 实测：构造器参数曾是**原始类型 long**，
            // 应用层传 null 时在**调用点**就拆箱 NPE 了 → 500，
            // 而「PROBE 规则必须绑定探测项」这条不变式（applyConditions 的 probeShaped）
            // 根本没机会执行。改成装箱 Long 之后，null 能进到领域层被拒。
            assertThatThrownBy(
                            () ->
                                    new AlertRule(
                                            1L,
                                            "无探测项的规则",
                                            (Long) null,
                                            1,
                                            AlertSeverity.CRITICAL,
                                            0,
                                            List.of("INBOX"),
                                            "tester",
                                            Instant.now()))
                    .as("可空的东西必须装箱：原始类型会把「缺参数」变成 500")
                    .isInstanceOf(com.nexora.core.common.exception.NexoraException.class)
                    .hasMessageContaining("不匹配");
        }
    }

    @Nested
    @DisplayName("Probe（用例 331–335）")
    class ProbeInvariants {

        /** 一个合法的 HTTP 探测。 */
        private Probe httpProbe(Long serverId, int interval, int timeout, int threshold) {
            return new Probe(
                    1L, serverId, ProbeKind.HTTP, "https://example.com/health",
                    interval, timeout, threshold, OPERATOR, NOW);
        }

        @Test
        @DisplayName("331 超时 >= 间隔 → 拒绝（否则上一轮没结束下一轮就开始）")
        void timeoutMustBeShorterThanInterval() {
            assertThatThrownBy(() -> httpProbe(null, 60, 60_000, 3))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> httpProbe(null, 60, 60_001, 3))
                    .isInstanceOf(NexoraException.class);
            // 边界：恰好 59 999 可以。
            assertThatCode(() -> httpProbe(null, 60, 59_999, 3)).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "间隔 {0} 秒 → 拒绝")
        @ValueSource(ints = {9, 0, -1, 3601})
        @DisplayName("332 间隔越界（< 10 或 > 3600）→ 拒绝")
        void intervalOutOfRange(int interval) {
            assertThatThrownBy(() -> httpProbe(null, interval, 1000, 3))
                    .isInstanceOf(NexoraException.class);
        }

        @ParameterizedTest(name = "阈值 {0} → 拒绝")
        @ValueSource(ints = {0, -1, 11})
        @DisplayName("333 连续失败阈值越界（< 1 或 > 10）→ 拒绝")
        void thresholdOutOfRange(int threshold) {
            assertThatThrownBy(() -> httpProbe(null, 60, 5000, threshold))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("334 TCP / PORT 缺 serverId → 拒绝（语义：它探测的是**一台服务器**）")
        void socketProbeRequiresServer() {
            assertThatThrownBy(
                            () ->
                                    new Probe(
                                            1L, null, ProbeKind.TCP, "db.internal:5432",
                                            60, 5000, 3, OPERATOR, NOW))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(
                            () ->
                                    new Probe(
                                            1L, null, ProbeKind.PORT, "db.internal:5432",
                                            60, 5000, 3, OPERATOR, NOW))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("335 HTTP 可以没有 serverId（它探测的是一个**服务**，可能在 LB 后面）")
        void httpProbeMayHaveNoServer() {
            assertThatCode(() -> httpProbe(null, 60, 5000, 3)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("目标形态与类型必须一致（HTTP 探测不能打 host:port）")
        void targetShapeMustMatchKind() {
            assertThatThrownBy(
                            () ->
                                    new Probe(
                                            1L, null, ProbeKind.HTTP, "example.com:8080",
                                            60, 5000, 3, OPERATOR, NOW))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(
                            () ->
                                    new Probe(
                                            1L, 7L, ProbeKind.TCP, "https://example.com",
                                            60, 5000, 3, OPERATOR, NOW))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("停用/启用是幂等的，且返回「是否发生了变化」")
        void enableDisableIsIdempotent() {
            Probe probe = httpProbe(null, 60, 5000, 3);

            assertThat(probe.disable(OPERATOR, NOW)).isTrue();
            assertThat(probe.disable(OPERATOR, NOW)).as("第二次停用没有变化").isFalse();
            assertThat(probe.enable(OPERATOR, NOW)).isTrue();
            assertThat(probe.enable(OPERATOR, NOW)).isFalse();
        }
    }

    @Nested
    @DisplayName("ProbeTarget（用例 336–337）")
    class ProbeTargets {

        @Test
        @DisplayName("336 HTTP 与 Socket 是**两个**值对象（防「合并成一个」）")
        void twoDistinctValueObjects() {
            ProbeTarget http = ProbeTarget.parse(ProbeKind.HTTP, "https://example.com/a");
            ProbeTarget socket = ProbeTarget.parse(ProbeKind.TCP, "example.com:443");

            assertThat(http.getClass()).isNotEqualTo(socket.getClass());
            assertThat(http).isInstanceOf(HttpProbeTarget.class);
            assertThat(socket).isInstanceOf(SocketProbeTarget.class);
            assertThat(http.value()).isEqualTo("https://example.com/a");
            assertThat(socket.value()).isEqualTo("example.com:443");
            assertThat(http.host()).isEqualTo("example.com");
            assertThat(socket.host()).isEqualTo("example.com");
        }

        @ParameterizedTest(name = "端口 {0} → 拒绝")
        @ValueSource(ints = {0, -1, 65536, 99999})
        @DisplayName("337 端口越界（0 / 65536）→ 拒绝")
        void portOutOfRange(int port) {
            assertThatThrownBy(() -> new SocketProbeTarget("db.internal", port))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("IPv6 字面量：按**最后一个**冒号切，并保留方括号写法")
        void ipv6Target() {
            SocketProbeTarget target = SocketProbeTarget.parse("[::1]:6379");

            assertThat(target.host()).isEqualTo("::1");
            assertThat(target.port()).isEqualTo(6379);
            assertThat(target.value())
                    .as("重新加回方括号 —— 否则 ::1:6379 是歧义的")
                    .isEqualTo("[::1]:6379");
        }

        @Test
        @DisplayName("缺冒号 / 端口不是数字 → 拒绝")
        void malformedSocketTarget() {
            assertThatThrownBy(() -> SocketProbeTarget.parse("example.com"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> SocketProbeTarget.parse("example.com:abc"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> SocketProbeTarget.parse(":80"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("HTTP 目标：只接受 http / https，且必须有主机")
        void httpTargetValidation() {
            assertThatThrownBy(() -> HttpProbeTarget.of("ftp://example.com"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> HttpProbeTarget.of("example.com"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> HttpProbeTarget.of("http://"))
                    .isInstanceOf(NexoraException.class);
            assertThatCode(() -> HttpProbeTarget.of("http://example.com")).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("AlertRule（用例 338–344）")
    class AlertRuleInvariants {

        /** 用 restore 构造任意字段组合（公开构造器只允许两种合法形状）。 */
        private AlertRule restore(
                AlertSource source,
                MetricKind metricKind,
                Comparator comparator,
                BigDecimal threshold,
                Long probeId,
                List<String> channels) {
            return AlertRule.restore(
                    1L, 1L, "规则", source, metricKind, comparator, threshold, probeId,
                    3, AlertSeverity.WARNING, 0, channels, true,
                    OPERATOR, NOW, OPERATOR, NOW, 0L);
        }

        @Test
        @DisplayName("338 METRIC 带 probeId → 拒绝")
        void metricMustNotCarryProbe() {
            assertThatThrownBy(
                            () ->
                                    restore(
                                            AlertSource.METRIC, MetricKind.CPU_USAGE, Comparator.GT,
                                            new BigDecimal("90"), 99L, List.of("EMAIL")))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("339 METRIC 缺 comparator / threshold → 拒绝")
        void metricMustCarryItsFields() {
            assertThatThrownBy(
                            () ->
                                    restore(
                                            AlertSource.METRIC, MetricKind.CPU_USAGE, null,
                                            new BigDecimal("90"), null, List.of("EMAIL")))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(
                            () ->
                                    restore(
                                            AlertSource.METRIC, MetricKind.CPU_USAGE, Comparator.GT,
                                            null, null, List.of("EMAIL")))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("340 PROBE 带 metricKind → 拒绝（两个方向都查）")
        void probeMustNotCarryMetricFields() {
            assertThatThrownBy(
                            () ->
                                    restore(
                                            AlertSource.PROBE, MetricKind.CPU_USAGE, Comparator.GT,
                                            new BigDecimal("90"), 99L, List.of("EMAIL")))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("341 渠道重复 → 拒绝（⚠️ 库层拦不住，只能靠领域层）")
        void duplicateChannelsRejected() {
            assertThatThrownBy(
                            () ->
                                    restore(
                                            AlertSource.PROBE, null, null, null, 99L,
                                            List.of("EMAIL", "EMAIL")))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("341 归一化后的重复也要拦（`email` 与 `EMAIL` 是同一个渠道）")
        void duplicateAfterNormalizationRejected() {
            assertThatThrownBy(
                            () ->
                                    restore(
                                            AlertSource.PROBE, null, null, null, 99L,
                                            List.of("email", " EMAIL ")))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("342 渠道为空 → 拒绝")
        void emptyChannelsRejected() {
            assertThatThrownBy(
                            () -> restore(AlertSource.PROBE, null, null, null, 99L, List.of()))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(
                            () -> restore(AlertSource.PROBE, null, null, null, 99L, null))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("344 级别为空 → 拒绝")
        void severityRequired() {
            assertThatThrownBy(
                            () ->
                                    AlertRule.restore(
                                            1L, 1L, "规则", AlertSource.PROBE, null, null, null,
                                            99L, 3, null, 0, List.of("EMAIL"), true,
                                            OPERATOR, NOW, OPERATOR, NOW, 0L))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️⚠️ 需要维度的指标**不能**用在规则上（否则规则永远求不出结果，且不报错）")
        void dimensionKindCannotBeUsedInRule() {
            // ⚠️ 告警的对象键只有 `server:<id>` / `probe:<id>` —— **装不下「哪一条维度」**。
            //    不拦的话规则会被正常创建，然后**永远停在「未知」**，而**不报错**。
            assertThatThrownBy(
                            () ->
                                    restore(
                                            AlertSource.METRIC, MetricKind.DISK_USED, Comparator.GT,
                                            new BigDecimal("90"), null, List.of("EMAIL")))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(
                            () ->
                                    restore(
                                            AlertSource.METRIC, MetricKind.NETWORK_RX, Comparator.GT,
                                            new BigDecimal("1000"), null, List.of("EMAIL")))
                    .isInstanceOf(NexoraException.class);
            // 标量指标不受影响。
            assertThatCode(
                            () ->
                                    restore(
                                            AlertSource.METRIC, MetricKind.CPU_USAGE, Comparator.GT,
                                            new BigDecimal("90"), null, List.of("EMAIL")))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("343 「比较符与指标相容」由**类型系统**保证：Comparator 恰好 {GT, LT}")
        void comparatorClosedSet() {
            // ⚠️ 02 §4.2 第 2 条的理由逐字是「阈值型告警只有 > / < 两种有意义」——
            //    因此 `!=` / `==` **根本无法表达**（类型层面已排除），
            //    剩下的只有「用户传了 != 」那一种失败，属**解析层**。
            assertThat(Comparator.values()).containsExactly(Comparator.GT, Comparator.LT);
        }

        @Test
        @DisplayName("⚠️ 481 AlertState **恰好** 4 个（OK / PENDING / FIRING / RESOLVED）")
        void alertStateClosedSet() {
            // ⚠️ 「恰好」而不是「包含」：多一个状态会让前端 `describeAlert` 落进
            //    默认分支（**静默显示错的话**），少一个会让某条迁移后的历史行读不出来。
            //    ⚠️ 与 M13 的两态（FIRING/RESOLVED）**刻意不同** —— 本模块多 OK/PENDING。
            assertThat(AlertState.values())
                    .containsExactly(
                            AlertState.OK, AlertState.PENDING, AlertState.FIRING, AlertState.RESOLVED);
        }

        @Test
        @DisplayName("⚠️ 482 ProbeKind **恰好** 3 个（HTTP / TCP / PORT）")
        void probeKindClosedSet() {
            // ⚠️ 探测种类决定「平台出站请求什么」：加一个 = 扩大出站面，
            //    前端与 `04` 的 probe-kinds 都要同步。
            assertThat(ProbeKind.values())
                    .containsExactly(ProbeKind.HTTP, ProbeKind.TCP, ProbeKind.PORT);
        }

        @Test
        @DisplayName("⚠️ 483 Granularity **恰好** 3 个（M5 / H1 / D1，**不含 RAW**）")
        void granularityClosedSet() {
            // ⚠️ `RAW` **刻意不存在**：原始样本由 M10 的采集表承载，
            //    本模块只做聚合档（`02` §3.4）—— 加一个 RAW 会让查询走「不聚合」路径，
            //    在 7 天窗口上直接把百万行拉进内存。
            assertThat(Granularity.values())
                    .containsExactly(Granularity.M5, Granularity.H1, Granularity.D1);
        }

        @Test
        @DisplayName("⚠️ 484 AlertSeverity **恰好** 2 个（WARNING / CRITICAL）")
        void alertSeverityClosedSet() {
            // ⚠️ 多一级会让「通知渠道怎么分级」失去唯一答案（`06` §3.2 只定义了两级的投递语义）。
            assertThat(AlertSeverity.values())
                    .containsExactly(AlertSeverity.WARNING, AlertSeverity.CRITICAL);
        }

        @Test
        @DisplayName("渠道被归一化成大写（去重的前提）")
        void channelsAreNormalized() {
            AlertRule rule =
                    restore(AlertSource.PROBE, null, null, null, 99L, List.of(" email ", "sms"));

            assertThat(rule.channels()).containsExactly("EMAIL", "SMS");
        }

        @Test
        @DisplayName("去抖次数 < 1 → 拒绝")
        void consecutiveBreachesAtLeastOne() {
            assertThatThrownBy(
                            () ->
                                    AlertRule.restore(
                                            1L, 1L, "规则", AlertSource.PROBE, null, null, null,
                                            99L, 0, AlertSeverity.WARNING, 0, List.of("EMAIL"), true,
                                            OPERATOR, NOW, OPERATOR, NOW, 0L))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("MetricBucket（⚠️ 不变式是**单向**的）")
    class BucketInvariants {

        @Test
        @DisplayName("「没有样本」不能带聚合值 → 拒绝")
        void noSamplesMeansNoValues() {
            assertThatThrownBy(() -> new MetricBucket(0L, new BigDecimal("5"), null, null, 0))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(
                            () ->
                                    new MetricBucket(
                                            0L, new BigDecimal("5"), new BigDecimal("5"),
                                            new BigDecimal("5"), 0))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("⚠️⚠️ 反例：「采了 3 次但一次也没读到」**必须**合法（写成双向等值会误拒）")
        void unreadableSamplesAreLegal() {
            // ⚠️ 03 §3.1 曾把它写成双向等值 → 这个**完全合法**的状态会被拒，
            //    于是「采不到」与「心跳没跑」变得不可区分（02 §6.1 要求保留这个区分）。
            assertThatCode(() -> new MetricBucket(0L, null, null, null, 3))
                    .doesNotThrowAnyException();

            MetricBucket unreadable = new MetricBucket(0L, null, null, null, 3);
            assertThat(unreadable.sampleCount()).isEqualTo(3);
            assertThat(unreadable.empty()).isTrue();

            MetricBucket noSamples = MetricBucket.emptyOf(0L);
            // ⚠️ 两者的 `empty()` 相同，**唯一**的区别是计数 —— 因此这个计数必须保留。
            assertThat(unreadable.empty()).isEqualTo(noSamples.empty());
            assertThat(unreadable.sampleCount()).isNotEqualTo(noSamples.sampleCount());
        }

        @Test
        @DisplayName("样本数为负 / min > max → 拒绝")
        void otherInvariants() {
            assertThatThrownBy(() -> new MetricBucket(0L, null, null, null, -1))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(
                            () ->
                                    new MetricBucket(
                                            0L, new BigDecimal("5"), new BigDecimal("9"),
                                            new BigDecimal("1"), 2))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("MetricKind / MetricCatalog（用例 345 / 369–374）")
    class CatalogInvariants {

        @Test
        @DisplayName("345 MetricKind **恰好**是那 15 个（「恰好」而不是「包含」）")
        void exactlyFifteenKinds() {
            assertThat(MetricKind.values())
                    .containsExactly(
                            MetricKind.CPU_USAGE,
                            MetricKind.LOAD_1,
                            MetricKind.LOAD_5,
                            MetricKind.LOAD_15,
                            MetricKind.MEMORY_AVAILABLE,
                            MetricKind.SWAP_FREE,
                            MetricKind.DISK_USED,
                            MetricKind.DISK_IO_READ,
                            MetricKind.DISK_IO_WRITE,
                            MetricKind.NETWORK_RX,
                            MetricKind.NETWORK_TX,
                            MetricKind.NETWORK_RX_PACKETS,
                            MetricKind.NETWORK_TX_PACKETS,
                            MetricKind.TCP_CONNECTIONS,
                            MetricKind.PROCESS_COUNT);
        }

        @Test
        @DisplayName("369 每个 MetricKind 都有对应的 M10 采集列（无遗漏）")
        void everyKindHasASource() {
            assertThat(MetricCatalog.sources()).hasSize(MetricKind.values().length);
            for (MetricKind kind : MetricKind.values()) {
                assertThat(MetricCatalog.sourceOf(kind).column()).isNotBlank();
            }
        }

        @Test
        @DisplayName("371 COUNTER **恰好**是网络字节·包数与磁盘 IO")
        void countersAreExactlyTheCumulativeOnes() {
            assertThat(
                            java.util.Arrays.stream(MetricKind.values())
                                    .filter(k -> k.aggregation() == MetricAggregation.COUNTER))
                    .containsExactlyInAnyOrder(
                            MetricKind.DISK_IO_READ,
                            MetricKind.DISK_IO_WRITE,
                            MetricKind.NETWORK_RX,
                            MetricKind.NETWORK_TX,
                            MetricKind.NETWORK_RX_PACKETS,
                            MetricKind.NETWORK_TX_PACKETS);
        }

        @Test
        @DisplayName("372 每个 MetricKind 都有单位（无量纲的用空串，但**不是 null**）")
        void everyKindHasAUnit() {
            for (MetricKind kind : MetricKind.values()) {
                assertThat(kind.unit()).as("%s 的单位", kind).isNotNull();
            }
        }

        @Test
        @DisplayName("374 需要 dimension 的**恰好**是「挂载点 / 网卡 / 设备」三类")
        void dimensionKinds() {
            assertThat(
                            java.util.Arrays.stream(MetricKind.values())
                                    .filter(MetricKind::needsDimension))
                    .containsExactlyInAnyOrder(
                            MetricKind.DISK_USED,
                            MetricKind.DISK_IO_READ,
                            MetricKind.DISK_IO_WRITE,
                            MetricKind.NETWORK_RX,
                            MetricKind.NETWORK_TX,
                            MetricKind.NETWORK_RX_PACKETS,
                            MetricKind.NETWORK_TX_PACKETS);
        }

        @Test
        @DisplayName("⚠️ jsonb 来源的字段名与 M10 的 record 分量逐字一致（跨模块契约）")
        void jsonFieldNamesMatchM10() {
            // ⚠️ 这几个名字**从未被 M10 自己的测试断言过**（01 §五 实验 2）——
            //    M10 一旦改名，本模块的解析会**静默返回空数组**。本断言就是那个缺口的守卫。
            assertThat(MetricCatalog.sourceOf(MetricKind.DISK_USED).jsonField()).isEqualTo("usedKb");
            assertThat(MetricCatalog.sourceOf(MetricKind.DISK_USED).dimensionKey()).isEqualTo("mount");
            assertThat(MetricCatalog.sourceOf(MetricKind.DISK_IO_READ).jsonField()).isEqualTo("readBytes");
            assertThat(MetricCatalog.sourceOf(MetricKind.DISK_IO_READ).dimensionKey()).isEqualTo("device");
            assertThat(MetricCatalog.sourceOf(MetricKind.NETWORK_RX).jsonField()).isEqualTo("rxBytes");
            assertThat(MetricCatalog.sourceOf(MetricKind.NETWORK_TX_PACKETS).jsonField())
                    .isEqualTo("txPackets");
            assertThat(MetricCatalog.sourceOf(MetricKind.NETWORK_RX).dimensionKey()).isEqualTo("iface");
        }

        @Test
        @DisplayName("标量来源不带 json 字段（自相矛盾的来源描述会被构造器拒）")
        void scalarSourcesHaveNoJsonField() {
            assertThat(MetricCatalog.sourceOf(MetricKind.CPU_USAGE).storage())
                    .isEqualTo(MetricCatalog.Storage.SCALAR);
            assertThat(MetricCatalog.sourceOf(MetricKind.CPU_USAGE).jsonField()).isNull();
            assertThatThrownBy(
                            () ->
                                    new MetricCatalog.Source(
                                            "x", MetricCatalog.Storage.SCALAR, "y", "z"))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
