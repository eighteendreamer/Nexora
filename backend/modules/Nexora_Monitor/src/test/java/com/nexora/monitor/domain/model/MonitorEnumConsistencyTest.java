package com.nexora.monitor.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M12 的枚举守卫）。
 *
 * <h2>★★ 最值钱的一条：{@code ck_rollup_empty_bucket} 是<strong>单向</strong>的</h2>
 * <p>{@code 03-database-design} 的原稿写成<strong>双向等值</strong>
 * （「没有样本 ⟺ 三个值全 NULL」），而那会禁掉
 * <strong>「采了 3 次但一次也没读到」</strong>这个<u>合法</u>状态 ——
 * 它正是本模块最重要的一条区分：<strong>「采不到」≠「心跳没跑」</strong>。
 *
 * <p>库层写成 {@code sample_count > 0 OR 三个值全 NULL}（单向），
 * 本测试因此<strong>必须断言「有样本但三个值全 NULL」被接受</strong> ——
 * 只测「没样本却有值被拒」的话，把约束改回双向<strong>照样全绿</strong>。
 *
 * <h2>★ 第二值钱：{@code ck_alert_state_shape} 是四分支的条件约束</h2>
 * <p>{@code first_breach_at} / {@code started_at} / {@code resolved_at} 的「必有 / 必空」
 * 按 {@code state} 分成四条分支。少一条 {@code IS NULL} 会让「OK 却带着 first_breach_at」
 * 这种自相矛盾的行写进去，而界面照常渲染 —— <strong>「这条告警到底响过没有」没有唯一答案</strong>。
 *
 * <h2>★ 第三条：{@code ck_rollup_bucket_aligned} 必须用 epoch 取模</h2>
 * <p>用 {@code extract(minute/hour …)} 会被 PG 标成 IMMUTABLE（{@code CHECK} 不拒绝它），
 * 但结果<strong>依赖会话时区</strong> ⇒ 同一行「从一个连接插得进去、从另一个连接插不进去」。
 * 本测试断言块里<strong>只有</strong> {@code extract(epoch …)}，且每个档位的模数 ==
 * {@link Granularity#seconds()}。
 */
class MonitorEnumConsistencyTest {

    private static final String V1200 = "db/migration/monitor/V1200__monitor_core.sql";
    private static final String V1201 =
            "db/migration/monitor/V1201__rollup_retention_index_per_tenant.sql";

    /** 按版本升序——顺序即语义，后出现的定义覆盖先出现的。 */
    private static final List<String> MIGRATIONS = List.of(V1200, V1201);

    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");
    private static final Pattern BETWEEN_INT = Pattern.compile("BETWEEN\\s+(\\d+)\\s+AND\\s+(\\d+)");
    private static final Pattern NOT_NULL_COLUMN = Pattern.compile("(\\w+)\\s+IS NOT NULL");
    private static final Pattern NULL_COLUMN = Pattern.compile("(\\w+)\\s+IS NULL");

    /** 「{@code state = 'X' AND …}」形态的分支（四分支条件约束）。 */
    private static final Pattern STATE_BRANCH = Pattern.compile("state = '([A-Z]+)'");

    /** 「{@code source = 'X' AND …}」形态的分支。 */
    private static final Pattern SOURCE_BRANCH = Pattern.compile("source = '([A-Z]+)'");

    /** 形状约束涉及的列（顺序无关，只用于穷举子集）。 */
    private static final List<String> ALERT_SHAPE_COLUMNS =
            List.of("first_breach_at", "started_at", "resolved_at");

    private static final List<String> RULE_SHAPE_COLUMNS =
            List.of("metric_kind", "comparator", "threshold", "probe_id");

    private static final Instant NOW = Instant.parse("2026-10-30T00:00:00Z");

    // ──────────────────────────────────────────────── 聚合桶

    @Test
    @DisplayName("★ 聚合档位：枚举取值 == ck_rollup_granularity，且模数 == seconds()")
    void 聚合档位与库层一致() {
        assertThat(names(Granularity.values())).isEqualTo(inList("ck_rollup_granularity"));
        assertThat(inList("ck_rollup_granularity")).containsExactlyInAnyOrder("M5", "H1", "D1");

        String block = latestBlock("ck_rollup_bucket_aligned");
        assertThat(block)
                .as(
                        "必须用 epoch 取模：extract(minute/hour/day …) 依赖会话时区，"
                                + "会让同一行「从一个连接插得进去、从另一个连接插不进去」")
                .contains("extract(epoch FROM bucket_start)")
                .doesNotContain("extract(minute")
                .doesNotContain("extract(hour")
                .doesNotContain("extract(day");

        for (Granularity granularity : Granularity.values()) {
            Matcher branch =
                    Pattern.compile(
                                    "granularity = '"
                                            + granularity.name()
                                            + "' AND \\(extract\\(epoch FROM bucket_start\\)::bigint % (\\d+)\\) = 0")
                            .matcher(block);
            assertThat(branch.find())
                    .as("%s 必须有一条「按 seconds() 对齐」的分支", granularity)
                    .isTrue();
            assertThat(Integer.parseInt(branch.group(1)))
                    .as("%s 的库层模数必须等于 Granularity.seconds()", granularity)
                    .isEqualTo(granularity.seconds());
        }
    }

    @Test
    @DisplayName("★ 桶对齐：两侧边界都测，alignDown 幂等")
    void 桶对齐与领域层一致() {
        for (Granularity granularity : Granularity.values()) {
            int seconds = granularity.seconds();
            long aligned = granularity.alignDown(1_700_000_000L);
            assertThat(aligned % seconds).as("%s 对齐后必须落在模数上", granularity).isZero();
            assertThat(granularity.alignDown(aligned))
                    .as("%s 的 alignDown 必须幂等", granularity)
                    .isEqualTo(aligned);

            // 恰好对齐 → 库层放行、领域层接受
            assertThatCode(() -> 聚合(granularity, aligned)).doesNotThrowAnyException();
            // 差 1 秒 → 库层拒绝、领域层拒绝
            assertThatThrownBy(() -> 聚合(granularity, aligned + 1))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    @DisplayName("★★ 空桶是单向的：「有样本但三值全 NULL」必须被接受")
    void 空桶形状是单向的() {
        String block = latestBlock("ck_rollup_empty_bucket");
        assertThat(block)
                .as("库层必须是 sample_count > 0 OR 三个值全 NULL 的**单向**写法")
                .contains("sample_count > 0")
                .contains("value_avg IS NULL")
                .contains("value_min IS NULL")
                .contains("value_max IS NULL")
                .doesNotContain("sample_count = 0");

        // ⚠️ 「采了 3 次，一次也没读到」是**合法**状态：它是「采不到」与「心跳没跑」唯一的区别
        assertThatCode(() -> new MetricBucket(0L, null, null, null, 3))
                .as("有样本但三值全 NULL 必须被接受——这是「采不到」的唯一表示")
                .doesNotThrowAnyException();
        // 没样本却带着值 → 自相矛盾
        assertThatThrownBy(() -> new MetricBucket(0L, BigDecimal.ONE, null, null, 0))
                .isInstanceOf(IllegalArgumentException.class);
        // 空桶与「有样本无值」都不算空
        assertThat(MetricBucket.emptyOf(0L).empty()).isTrue();
        assertThat(new MetricBucket(0L, null, null, null, 3).empty())
                .as("empty() 只看 avg 是否为空，与 sampleCount 无关")
                .isTrue();
    }

    @Test
    @DisplayName("★ 桶最小值不大于最大值：库层 CHECK 与 MetricBucket 同一条")
    void 桶最小值不大于最大值() {
        assertThat(latestBlock("ck_rollup_min_le_max"))
                .contains("value_min IS NULL")
                .contains("value_max IS NULL")
                .contains("value_min <= value_max");

        assertThatCode(() -> new MetricBucket(0L, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, 1))
                .doesNotThrowAnyException();
        assertThatThrownBy(
                        () ->
                                new MetricBucket(
                                        0L, BigDecimal.ONE, new BigDecimal("2"), BigDecimal.ONE, 1))
                .isInstanceOf(IllegalArgumentException.class);
        // 单边为 NULL 时库层放行（NULL 比较是「未知」）
        assertThatCode(() -> new MetricBucket(0L, BigDecimal.ONE, null, BigDecimal.ONE, 1))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ 样本数非负：ck_rollup_count_non_negative 与 MetricBucket 同一条")
    void 样本数非负() {
        assertThat(latestBlock("ck_rollup_count_non_negative")).contains("sample_count >= 0");
        assertThatCode(() -> new MetricBucket(0L, null, null, null, 0)).doesNotThrowAnyException();
        assertThatThrownBy(() -> new MetricBucket(0L, null, null, null, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("★ 维度：列宽 128、null 归一成空串、needsDimension 只有领域层守")
    void 维度形状与领域层一致() {
        assertThat(columnWidth("observability.metric_rollup", "dimension"))
                .isEqualTo(MetricRollup.DIMENSION_MAX_LENGTH)
                .isEqualTo(128);
        assertThat(read(V1200))
                .as(
                        "dimension 必须是 NOT NULL DEFAULT ''：PG 里两个 NULL 互不相等，"
                                + "用 NULL 表示「无维度」会让 uk_rollup 的去重完全失效")
                .containsPattern("dimension\\s+varchar\\(128\\)\\s+NOT NULL\\s+DEFAULT ''");

        // ⚠️ 「该有维度就有」库层管不了（'' 是合法值）⇒ 单侧守卫
        assertThat(latestBlock("ck_rollup_granularity")).doesNotContain("dimension");

        assertThat(聚合(MetricKind.CPU_USAGE, null).dimension()).isEmpty();
        assertThat(聚合(MetricKind.DISK_USED, "sda1").dimension()).isEqualTo("sda1");
        assertThat(聚合(MetricKind.DISK_USED, "").dimensionMatchesKind())
                .as("按维度细分的指标不能没有维度")
                .isFalse();
        assertThat(聚合(MetricKind.CPU_USAGE, "x").dimensionMatchesKind())
                .as("不按维度细分的指标不该带维度")
                .isFalse();
        assertThatThrownBy(() -> 聚合(MetricKind.DISK_USED, "a".repeat(129)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatCode(() -> 聚合(MetricKind.DISK_USED, "a".repeat(128)))
                .doesNotThrowAnyException();
    }

    // ──────────────────────────────────────────────── 探测

    @Test
    @DisplayName("★ 探测类型：ck_probe_kind + requiresServer 恰是「非 HTTP」+ 归属服务器可空规则")
    void 探测类型与库层一致() {
        assertThat(names(ProbeKind.values())).isEqualTo(inList("ck_probe_kind"));
        assertThat(inList("ck_probe_kind")).containsExactlyInAnyOrder("HTTP", "TCP", "PORT");

        Set<String> requiring = new LinkedHashSet<>();
        for (ProbeKind kind : ProbeKind.values()) {
            if (kind.requiresServer()) {
                requiring.add(kind.name());
            }
        }
        assertThat(requiring).as("只有 HTTP 的探测对象是一个服务（可能在 LB 后面）").containsExactly("TCP", "PORT");

        assertThat(latestBlock("ck_probe_server_required"))
                .as("库层的「HTTP 之外必须有 server_id」必须与 requiresServer() 同一条规则")
                .contains("kind = 'HTTP' OR server_id IS NOT NULL");
        assertThat(latestBlock("ck_probe_server_positive"))
                .contains("server_id IS NULL OR server_id > 0");

        assertThatCode(() -> 探测(ProbeKind.HTTP, null)).doesNotThrowAnyException();
        for (ProbeKind kind : List.of(ProbeKind.TCP, ProbeKind.PORT)) {
            assertThatThrownBy(() -> 探测(kind, null))
                    .as("%s 探测必须指定归属服务器", kind)
                    .isInstanceOf(NexoraException.class);
        }
        assertThatThrownBy(() -> 探测(ProbeKind.TCP, 0L)).isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★★ 探测间隔 / 超时 / 阈值：三处两侧边界都测，超时必须严格短于间隔")
    void 探测间隔与超时() {
        Matcher interval = BETWEEN_INT.matcher(latestBlock("ck_probe_interval"));
        assertThat(interval.find()).isTrue();
        assertThat(Integer.parseInt(interval.group(1)))
                .isEqualTo(Probe.MIN_INTERVAL_SECONDS)
                .isEqualTo(10);
        assertThat(Integer.parseInt(interval.group(2)))
                .isEqualTo(Probe.MAX_INTERVAL_SECONDS)
                .isEqualTo(3600);

        Matcher threshold = BETWEEN_INT.matcher(latestBlock("ck_probe_threshold"));
        assertThat(threshold.find()).isTrue();
        assertThat(Integer.parseInt(threshold.group(1)))
                .isEqualTo(Probe.MIN_FAILURE_THRESHOLD)
                .isEqualTo(1);
        assertThat(Integer.parseInt(threshold.group(2)))
                .isEqualTo(Probe.MAX_FAILURE_THRESHOLD)
                .isEqualTo(10);

        assertThat(latestBlock("ck_probe_timeout_positive")).contains("timeout_millis > 0");
        assertThat(latestBlock("ck_probe_timeout_lt_interval"))
                .as("库层是严格小于：timeout_millis < interval_seconds * 1000")
                .contains("timeout_millis < interval_seconds * 1000");

        // 间隔：两侧边界
        assertThatCode(() -> 探测(10, 1, 1)).doesNotThrowAnyException();
        assertThatCode(() -> 探测(3600, 3_599_999, 10)).doesNotThrowAnyException();
        assertThatThrownBy(() -> 探测(9, 1, 1)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 探测(3601, 1, 1)).isInstanceOf(NexoraException.class);

        // 超时：恰好等于间隔 × 1000 必须被拒（「短于」是严格的）
        assertThatThrownBy(() -> 探测(10, 10_000, 1))
                .as("超时恰好等于间隔时必须被拒——否则上一轮还没结束下一轮就开始")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 探测(10, 0, 1)).isInstanceOf(NexoraException.class);

        // 阈值：两侧边界
        assertThatCode(() -> 探测(10, 1, 1)).doesNotThrowAnyException();
        assertThatCode(() -> 探测(10, 1, 10)).doesNotThrowAnyException();
        assertThatThrownBy(() -> 探测(10, 1, 0)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 探测(10, 1, 11)).isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★★ 探测结果形状是双向的：成功 ⟺ 没有失败原因（穷举 2×2）")
    void 探测结果形状是双向的() {
        String block = latestBlock("ck_probe_result_shape");
        assertThat(block)
                .as(
                        "必须是双向：只写单向会让「成功却有失败原因」这种自相矛盾的行通过")
                .contains("success AND failure_reason IS NULL")
                .contains("NOT success AND failure_reason IS NOT NULL");

        for (boolean success : new boolean[] {true, false}) {
            for (boolean hasReason : new boolean[] {true, false}) {
                boolean dbAccepts = success == !hasReason;
                boolean domainAccepts =
                        accepts(
                                () ->
                                        new ProbeResult(
                                                null, 1L, 1L, NOW, success, 12, 200,
                                                hasReason ? "timeout" : null));
                assertThat(domainAccepts)
                        .as("success=%s, failureReason %s：库层判定 %s", success, hasReason ? "有值" : "为 NULL", dbAccepts)
                        .isEqualTo(dbAccepts);
            }
        }

        assertThat(ProbeResult.success(1L, 1L, NOW, 12, 200).failureReason()).isNull();
        assertThat(ProbeResult.failure(1L, 1L, NOW, null, null, "refused").failureReason())
                .isEqualTo("refused");
    }

    @Test
    @DisplayName("★ 探测耗时非负、失败原因 ≤ 64")
    void 探测耗时与失败原因长度() {
        assertThat(latestBlock("ck_probe_result_latency"))
                .contains("latency_ms IS NULL OR latency_ms >= 0");
        assertThat(columnWidth("observability.probe_result", "failure_reason"))
                .isEqualTo(ProbeResult.FAILURE_REASON_MAX_LENGTH)
                .isEqualTo(64);

        assertThatCode(() -> ProbeResult.success(1L, 1L, NOW, 0, 200))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> ProbeResult.success(1L, 1L, NOW, -1, 200))
                .isInstanceOf(NexoraException.class);
        // NULL 耗时合法（连不上时没有耗时）
        assertThatCode(() -> ProbeResult.failure(1L, 1L, NOW, null, null, "refused"))
                .doesNotThrowAnyException();

        assertThatCode(() -> ProbeResult.failure(1L, 1L, NOW, 1, null, "a".repeat(64)))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> ProbeResult.failure(1L, 1L, NOW, 1, null, "a".repeat(65)))
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── 告警规则

    @Test
    @DisplayName("★ 规则来源 / 级别 / 比较符：三处枚举与库层一一对应")
    void 规则枚举与库层一致() {
        assertThat(names(AlertSource.values())).isEqualTo(inList("ck_rule_source"));
        assertThat(inList("ck_rule_source")).containsExactlyInAnyOrder("METRIC", "PROBE");
        assertThat(names(AlertSeverity.values())).isEqualTo(inList("ck_rule_severity"));
        assertThat(inList("ck_rule_severity")).containsExactlyInAnyOrder("WARNING", "CRITICAL");

        // comparator 可空（PROBE 规则没有比较符），因此是「IS NULL OR IN (...)」
        String comparatorBlock = latestBlock("ck_rule_comparator");
        assertThat(comparatorBlock).contains("comparator IS NULL OR comparator IN (");
        assertThat(quoted(comparatorBlock))
                .as("非空时取值集合必须与枚举一一对应")
                .containsExactlyInAnyOrder("GT", "LT");
        assertThat(names(Comparator.values())).containsExactlyInAnyOrder("GT", "LT");

        // 方向：相等时**两个都不满足**（严格比较）
        assertThat(Comparator.GT.test(5, 5)).isFalse();
        assertThat(Comparator.LT.test(5, 5)).isFalse();
        assertThat(Comparator.GT.test(5.1, 5)).isTrue();
        assertThat(Comparator.LT.test(4.9, 5)).isTrue();
    }

    @Test
    @DisplayName("★★ 规则条件字段与来源「恰好」匹配：穷举 2 来源 × 2 形态，库层与领域层同判据")
    void 规则条件字段与来源恰好匹配() {
        Map<String, Clause> shape = ruleShape();
        assertThat(shape).containsOnlyKeys("METRIC", "PROBE");

        List<Set<String>> all = subsets(RULE_SHAPE_COLUMNS);
        for (Map.Entry<String, Clause> entry : shape.entrySet()) {
            Set<String> required = entry.getValue().required();
            Set<String> forbidden = entry.getValue().forbidden();
            if (!forbidden.isEmpty()) {
                assertThat(required).doesNotContainAnyElementsOf(forbidden);
            }
            List<Set<String>> accepted =
                    all.stream()
                            .filter(present -> present.containsAll(required))
                            .filter(present -> present.stream().noneMatch(forbidden::contains))
                            .toList();
            int optional = RULE_SHAPE_COLUMNS.size() - required.size() - forbidden.size();
            assertThat(accepted)
                    .as("%s 分支必须恰好放行 2^%d 种组合（「恰好匹配」不是「至少」）", entry.getKey(), optional)
                    .hasSize(1 << optional);
        }

        // 领域层：两个构造器产出的字段组合，必须正好是库层放行的那一种
        AlertRule metric = 指标规则();
        assertThat(metric.source()).isEqualTo(AlertSource.METRIC);
        assertThat(presentRuleColumns(metric))
                .as("METRIC 规则恰好三个条件列，且不带 probe_id")
                .isEqualTo(Set.of("metric_kind", "comparator", "threshold"));
        assertRuleAccepted(shape, metric);

        AlertRule probe = 探测规则();
        assertThat(probe.source()).isEqualTo(AlertSource.PROBE);
        assertThat(presentRuleColumns(probe))
                .as("PROBE 规则只带 probe_id")
                .isEqualTo(Set.of("probe_id"));
        assertRuleAccepted(shape, probe);

        // ⚠️ 两种「都填」/「都不填」在领域层**结构上不可达**（构造器分流），
        //    因此那两态只能由库层挡 —— 这正是「两层都要有」的理由。
        assertThat(accepts(() -> AlertRule.restore(
                        1L, 1L, "r", AlertSource.METRIC, MetricKind.CPU_USAGE, Comparator.GT,
                        BigDecimal.ONE, 9L, 1, AlertSeverity.WARNING, 0,
                        List.of("EMAIL"), true, "alice", NOW, "alice", NOW, 0L)))
                .as("「都填」必须被领域层拒（否则「这条规则在判什么」没有唯一答案）")
                .isFalse();
    }

    @Test
    @DisplayName("★★ 渠道：库层只守非空（cardinality，不是 array_length），去重是单侧守卫")
    void 规则渠道非空且不重复() {
        String block = latestBlock("ck_rule_channels_not_empty");
        assertThat(block)
                .as("必须用 cardinality：array_length 对空数组返回 NULL，而 CHECK 把 NULL 当通过")
                .contains("cardinality(channels) >= 1")
                .doesNotContain("array_length");

        // ⚠️ 库层没有「元素不重复」的约束（PG 不许 CHECK 里写子查询）⇒ 单侧守卫
        assertThat(block)
                .as("若这条约束开始出现去重语义，说明库层补了守卫——请把本用例改成双向")
                .doesNotContain("unnest")
                .doesNotContain("count(DISTINCT");

        assertThatThrownBy(
                        () ->
                                new AlertRule(
                                        1L, "r", MetricKind.CPU_USAGE, Comparator.GT, BigDecimal.ONE,
                                        1, AlertSeverity.WARNING, 0, List.of(), "alice", NOW))
                .as("空渠道 = 规则永远不会通知任何人")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                new AlertRule(
                                        1L, "r", MetricKind.CPU_USAGE, Comparator.GT, BigDecimal.ONE,
                                        1, AlertSeverity.WARNING, 0,
                                        List.of("EMAIL", "EMAIL"), "alice", NOW))
                .as("重复渠道会让同一条告警发两次")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                new AlertRule(
                                        1L, "r", MetricKind.CPU_USAGE, Comparator.GT, BigDecimal.ONE,
                                        1, AlertSeverity.WARNING, 0,
                                        Arrays.asList("EMAIL", null), "alice", NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                new AlertRule(
                                        1L, "r", MetricKind.CPU_USAGE, Comparator.GT, BigDecimal.ONE,
                                        1, AlertSeverity.WARNING, 0,
                                        List.of("EMAIL", "  "), "alice", NOW))
                .isInstanceOf(NexoraException.class);

        // 归一：去空白 + 大写（库层是裸字符串数组，不做归一）
        assertThat(
                        new AlertRule(
                                        1L, "r", MetricKind.CPU_USAGE, Comparator.GT, BigDecimal.ONE,
                                        1, AlertSeverity.WARNING, 0,
                                        List.of(" email "), "alice", NOW)
                                .channels())
                .containsExactly("EMAIL");
        // 归一后重复也要拒（"email" 与 "EMAIL" 是同一条）
        assertThatThrownBy(
                        () ->
                                new AlertRule(
                                        1L, "r", MetricKind.CPU_USAGE, Comparator.GT, BigDecimal.ONE,
                                        1, AlertSeverity.WARNING, 0,
                                        List.of("email", "EMAIL"), "alice", NOW))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 连续触发次数 ≥1、沉默期 ≥0；沉默期上限只有领域层守")
    void 连续触发次数与沉默期() {
        assertThat(latestBlock("ck_rule_breaches")).contains("consecutive_breaches >= 1");
        assertThat(latestBlock("ck_rule_silence")).contains("silence_minutes >= 0");

        // ⚠️ 库层对 silence_minutes 只有下界；上限（7 天）是领域层的
        assertThat(latestBlock("ck_rule_silence"))
                .as("若库层补了上限，请把本断言改成双向")
                .doesNotContain("<= 10080");

        assertThatThrownBy(
                        () ->
                                new AlertRule(
                                        1L, "r", MetricKind.CPU_USAGE, Comparator.GT, BigDecimal.ONE,
                                        0, AlertSeverity.WARNING, 0, List.of("EMAIL"), "alice", NOW))
                .as("连续 0 次就触发 = 每条规则立刻响")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                new AlertRule(
                                        1L, "r", MetricKind.CPU_USAGE, Comparator.GT, BigDecimal.ONE,
                                        1, AlertSeverity.WARNING, -1, List.of("EMAIL"), "alice", NOW))
                .isInstanceOf(NexoraException.class);
        assertThatCode(
                        () ->
                                new AlertRule(
                                        1L, "r", MetricKind.CPU_USAGE, Comparator.GT, BigDecimal.ONE,
                                        1, AlertSeverity.WARNING, 10_080, List.of("EMAIL"), "alice", NOW))
                .doesNotThrowAnyException();

        assertThat(Alert.MAX_SILENCE_MINUTES).isEqualTo(7 * 24 * 60);
    }

    // ──────────────────────────────────────────────── 告警

    @Test
    @DisplayName("★ 告警状态：取值 == ck_alert_state，状态机合法边恰好 7 条")
    void 告警状态与库层一致() {
        assertThat(names(AlertState.values())).isEqualTo(inList("ck_alert_state"));
        assertThat(inList("ck_alert_state"))
                .containsExactlyInAnyOrder("OK", "PENDING", "FIRING", "RESOLVED");

        int allowed = 0;
        for (AlertState from : AlertState.values()) {
            for (AlertState to : AlertState.values()) {
                boolean ok = accepts(() -> from.requireTransitionTo(to));
                boolean expected =
                        switch (from) {
                            case OK -> to == AlertState.PENDING;
                            case PENDING ->
                                    to == AlertState.OK
                                            || to == AlertState.PENDING
                                            || to == AlertState.FIRING;
                            case FIRING -> to == AlertState.FIRING || to == AlertState.RESOLVED;
                            case RESOLVED -> to == AlertState.OK || to == AlertState.PENDING;
                        };
                assertThat(ok)
                        .as("状态机 %s → %s 的判定与 02 §3.3 不一致", from, to)
                        .isEqualTo(expected);
                if (ok) {
                    allowed++;
                }
            }
        }
        assertThat(allowed)
                .as(
                        "8 条合法边 = 2 条自反（PENDING→PENDING、FIRING→FIRING）"
                                + " + 6 条跨状态（OK↔PENDING、PENDING→FIRING、FIRING→RESOLVED、"
                                + "RESOLVED→OK/PENDING）")
                .isEqualTo(8);
        assertThat(AlertState.PENDING.firesOn(AlertState.FIRING)).isTrue();
        assertThat(AlertState.FIRING.resolvesOn(AlertState.RESOLVED)).isTrue();
        assertThat(AlertState.OK.firesOn(AlertState.FIRING)).isFalse();
    }

    @Test
    @DisplayName("★★ 告警状态形状：四分支穷举 2^3，再走真实状态机验证产出行落在放行集合")
    void 告警状态形状与库层一致() {
        Map<String, Clause> shape = alertShape();
        assertThat(shape)
                .as("四条分支：OK / PENDING / FIRING / RESOLVED")
                .containsOnlyKeys("OK", "PENDING", "FIRING", "RESOLVED");

        List<Set<String>> all = subsets(ALERT_SHAPE_COLUMNS);
        for (Map.Entry<String, Clause> entry : shape.entrySet()) {
            Set<String> required = entry.getValue().required();
            Set<String> forbidden = entry.getValue().forbidden();
            if (!forbidden.isEmpty()) {
                assertThat(required).doesNotContainAnyElementsOf(forbidden);
            }
            List<Set<String>> accepted =
                    all.stream()
                            .filter(present -> present.containsAll(required))
                            .filter(present -> present.stream().noneMatch(forbidden::contains))
                            .toList();
            int optional = ALERT_SHAPE_COLUMNS.size() - required.size() - forbidden.size();
            assertThat(accepted)
                    .as("%s 必须恰好放行 2^%d 种组合", entry.getKey(), optional)
                    .hasSize(1 << optional);
        }

        // 真实状态机：OK → PENDING → FIRING → RESOLVED，每步的产出都必须落在放行集合里
        Alert alert = new Alert(1L, 1L, Alert.serverSubject(7L), NOW);
        assertAccepted(shape, alert);

        alert.transitionTo(AlertState.PENDING, 1, NOW);
        assertAccepted(shape, alert);

        alert.transitionTo(AlertState.FIRING, 3, NOW);
        assertAccepted(shape, alert);

        alert.transitionTo(AlertState.RESOLVED, 0, NOW);
        assertAccepted(shape, alert);

        // 回到 OK：三个时刻全部清空（否则「响过没有」没有唯一答案）
        alert.transitionTo(AlertState.OK, 0, NOW);
        assertAccepted(shape, alert);
        assertThat(alert.firstBreachAt()).isNull();
        assertThat(alert.startedAt()).isNull();
        assertThat(alert.resolvedAt()).isNull();
    }

    @Test
    @DisplayName("★ 恢复时刻不得早于触发时刻：库层跨列 CHECK 与领域层同一条")
    void 告警恢复不早于触发() {
        assertThat(latestBlock("ck_alert_resolved_after_started"))
                .contains("resolved_at IS NULL")
                .contains("started_at IS NULL")
                .contains("resolved_at >= started_at");

        assertThatThrownBy(
                        () ->
                                Alert.restore(
                                        1L, 1L, 1L, "server:7", AlertState.RESOLVED, 0, NOW,
                                        NOW, NOW.minusSeconds(1), null, null, null, null, NOW, NOW,
                                        0L))
                .as("恢复早于触发是自相矛盾的行——领域层也必须拦住（库层只是兜底）")
                .isInstanceOf(NexoraException.class);
        assertThatCode(
                        () ->
                                Alert.restore(
                                        1L, 1L, 1L, "server:7", AlertState.RESOLVED, 0, NOW,
                                        NOW, NOW, null, null, null, null, NOW, NOW, 0L))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ 告警连续不满足次数非负 + 状态形状在 restore 时也校验")
    void 告警连续不满足次数非负() {
        assertThat(latestBlock("ck_alert_breaches")).contains("consecutive_breaches >= 0");

        assertThatThrownBy(
                        () ->
                                Alert.restore(
                                        1L, 1L, 1L, "server:7", AlertState.OK, -1, null, null,
                                        null, null, null, null, null, NOW, NOW, 0L))
                .isInstanceOf(NexoraException.class);

        // ⚠️ restore 不经过 transitionTo，因此形状必须自己校验
        assertThatThrownBy(
                        () ->
                                Alert.restore(
                                        1L, 1L, 1L, "server:7", AlertState.FIRING, 0, NOW, null,
                                        null, null, null, null, null, NOW, NOW, 0L))
                .as("FIRING 却没有 started_at：restore 必须拒绝，否则矛盾行能从「读回来的路径」进来")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 告警对象键：列宽 64 与上限一致，server:/probe: 两种前缀")
    void 告警对象键形状() {
        assertThat(columnWidth("observability.alert", "subject_key"))
                .isEqualTo(Alert.SUBJECT_KEY_MAX_LENGTH)
                .isEqualTo(64);
        assertThat(Alert.serverSubject(7L)).isEqualTo("server:7");
        assertThat(Alert.probeSubject(7L)).isEqualTo("probe:7");

        assertThatThrownBy(() -> new Alert(1L, 1L, "  ", NOW)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new Alert(1L, 1L, "a".repeat(65), NOW))
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> new Alert(1L, 1L, "a".repeat(64), NOW)).doesNotThrowAnyException();
    }

    // ──────────────────────────────────────────────── 正数 / 唯一索引

    @Test
    @DisplayName("★ 五处 tenant_id > 0 + 服务器 / 探测 / 规则标识为正")
    void 租户与标识为正() {
        for (String constraint :
                List.of(
                        "ck_rollup_tenant_positive",
                        "ck_probe_tenant_positive",
                        "ck_probe_result_tenant_positive",
                        "ck_rule_tenant_positive",
                        "ck_alert_tenant_positive")) {
            assertThat(latestBlock(constraint))
                    .as("%s 必须是 tenant_id > 0", constraint)
                    .contains("tenant_id > 0");
        }
        assertThat(latestBlock("ck_rollup_server_positive")).contains("server_id > 0");
        assertThat(latestBlock("ck_probe_result_probe_positive")).contains("probe_id > 0");
        assertThat(latestBlock("ck_alert_rule_positive")).contains("rule_id > 0");
        assertThat(latestBlock("ck_rule_probe_positive"))
                .contains("probe_id IS NULL OR probe_id > 0");

        assertThatThrownBy(() -> 聚合(0L, 1L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> 聚合(1L, 0L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> 探测(0L)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new Alert(0L, 1L, "server:1", NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new Alert(1L, 0L, "server:1", NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                new AlertRule(
                                        0L, "r", MetricKind.CPU_USAGE, Comparator.GT, BigDecimal.ONE,
                                        1, AlertSeverity.WARNING, 0, List.of("EMAIL"), "alice", NOW))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 两处「可空列 + 唯一索引」必须用哨兵/非空默认值，否则去重完全失效")
    void 唯一索引的NULL语义() {
        assertThat(read(V1200))
                .as(
                        "dimension 用 '' 而不是 NULL：PG 里两个 NULL 互不相等，"
                                + "用 NULL 会让 uk_rollup 的去重完全失效")
                .containsPattern("dimension\\s+varchar\\(128\\)\\s+NOT NULL\\s+DEFAULT ''");
        assertThat(read(V1200))
                .as("server_id 可空 ⇒ 唯一索引必须用 COALESCE(server_id, 0) 表达式索引")
                .contains("(tenant_id, kind, COALESCE(server_id, 0), target)");

        // 哨兵 0 之所以安全：tenant_id > 0 与 server_id 的正数约束保证 0 不是合法值
        assertThat(latestBlock("ck_probe_server_positive"))
                .contains("server_id IS NULL OR server_id > 0");
        // 一条规则对一个对象只有一条告警（它是「当前状态」，不是历史）
        assertThat(read(V1200)).contains("(tenant_id, rule_id, subject_key)");
    }

    // ──────────────────────────────────────────────── 夹具

    private static MetricRollup 聚合(Granularity granularity, long bucketStart) {
        return new MetricRollup(
                1L, 1L, MetricKind.CPU_USAGE, "", granularity,
                MetricBucket.emptyOf(bucketStart));
    }

    private static MetricRollup 聚合(MetricKind kind, String dimension) {
        return new MetricRollup(1L, 1L, kind, dimension, Granularity.M5, MetricBucket.emptyOf(0L));
    }

    private static MetricRollup 聚合(long tenantId, long serverId) {
        return new MetricRollup(
                tenantId, serverId, MetricKind.CPU_USAGE, "", Granularity.M5,
                MetricBucket.emptyOf(0L));
    }

    private static Probe 探测(ProbeKind kind, Long serverId) {
        return new Probe(1L, serverId, kind, 目标(kind), 60, 5_000, 3, "alice", NOW);
    }

    private static Probe 探测(int intervalSeconds, int timeoutMillis, int threshold) {
        return new Probe(
                1L, 1L, ProbeKind.TCP, "127.0.0.1:22", intervalSeconds, timeoutMillis, threshold,
                "alice", NOW);
    }

    private static Probe 探测(long tenantId) {
        return new Probe(tenantId, 1L, ProbeKind.TCP, "127.0.0.1:22", 60, 5_000, 3, "alice", NOW);
    }

    private static String 目标(ProbeKind kind) {
        return switch (kind) {
            case HTTP -> "https://example.com/health";
            case TCP -> "127.0.0.1:22";
            case PORT -> "127.0.0.1:443";
        };
    }

    private static AlertRule 指标规则() {
        return new AlertRule(
                1L, "cpu", MetricKind.CPU_USAGE, Comparator.GT, BigDecimal.valueOf(90), 3,
                AlertSeverity.CRITICAL, 10, List.of("EMAIL"), "alice", NOW);
    }

    private static AlertRule 探测规则() {
        return new AlertRule(
                1L, "probe", 9L, 3, AlertSeverity.WARNING, 10, List.of("EMAIL"), "alice", NOW);
    }

    private static Set<String> presentRuleColumns(AlertRule rule) {
        Set<String> present = new LinkedHashSet<>();
        if (rule.metricKind() != null) {
            present.add("metric_kind");
        }
        if (rule.comparator() != null) {
            present.add("comparator");
        }
        if (rule.threshold() != null) {
            present.add("threshold");
        }
        if (rule.probeId() != null) {
            present.add("probe_id");
        }
        return present;
    }

    private static Set<String> presentAlertColumns(Alert alert) {
        Set<String> present = new LinkedHashSet<>();
        if (alert.firstBreachAt() != null) {
            present.add("first_breach_at");
        }
        if (alert.startedAt() != null) {
            present.add("started_at");
        }
        if (alert.resolvedAt() != null) {
            present.add("resolved_at");
        }
        return present;
    }

    private static void assertAccepted(Map<String, Clause> shape, Alert alert) {
        Clause clause = shape.get(alert.state().name());
        assertThat(clause).as("库层没有 %s 分支", alert.state()).isNotNull();
        Set<String> present = presentAlertColumns(alert);
        assertThat(present)
                .as(
                        "领域层产出的 %s 行必须被库层放行：必填 %s，必空 %s",
                        alert.state(), clause.required(), clause.forbidden())
                .containsAll(clause.required());
        if (!clause.forbidden().isEmpty()) {
            assertThat(present).doesNotContainAnyElementsOf(clause.forbidden());
        }
    }

    /**
     * 断言领域层产出的规则，其条件字段组合落在库层该分支的放行集合里。
     *
     * <p>⚠️ 这是本测试<strong>唯一</strong>能抓住「库层换了要求的那一列」的断言：
     * 只数「放行几种组合」的话，把 {@code probe_id IS NULL} 改成 {@code IS NOT NULL}
     * 放行数量<strong>不变</strong>（仍然是 1 种），计数断言全绿。
     *
     * @param shape 库层分支
     * @param rule  领域层产出的规则
     */
    private static void assertRuleAccepted(Map<String, Clause> shape, AlertRule rule) {
        Clause clause = shape.get(rule.source().name());
        assertThat(clause).as("库层没有 %s 分支", rule.source()).isNotNull();
        Set<String> present = presentRuleColumns(rule);
        assertThat(present)
                .as(
                        "领域层产出的 %s 规则必须被库层放行：必填 %s，必空 %s",
                        rule.source(), clause.required(), clause.forbidden())
                .containsAll(clause.required());
        if (!clause.forbidden().isEmpty()) {
            assertThat(present).doesNotContainAnyElementsOf(clause.forbidden());
        }
    }

    // ──────────────────────────────────────────────── 解析

    /**
     * 解析 {@code ck_alert_state_shape} 的四条分支。
     *
     * @return 状态名 → 子句
     */
    private static Map<String, Clause> alertShape() {
        return shape(latestBlock("ck_alert_state_shape"), STATE_BRANCH);
    }

    /**
     * 解析 {@code ck_rule_source_fields} 的两条分支。
     *
     * @return 来源名 → 子句
     */
    private static Map<String, Clause> ruleShape() {
        return shape(latestBlock("ck_rule_source_fields"), SOURCE_BRANCH);
    }

    /**
     * 把「{@code xxx = 'X' AND 列 IS [NOT] NULL …}」形态的多分支约束解析成子句。
     *
     * @param block   约束片段
     * @param pattern 分支锚点（{@code state = 'X'} / {@code source = 'X'}）
     * @return 分支键 → 子句
     */
    private static Map<String, Clause> shape(String block, Pattern pattern) {
        Map<String, Clause> result = new LinkedHashMap<>();
        for (String segment : block.split("\\s+OR\\s+\\(")) {
            Matcher anchor = pattern.matcher(segment);
            if (!anchor.find()) {
                continue;
            }
            Set<String> required = new LinkedHashSet<>();
            Matcher notNull = NOT_NULL_COLUMN.matcher(segment);
            while (notNull.find()) {
                required.add(notNull.group(1));
            }
            Set<String> forbidden = new LinkedHashSet<>();
            Matcher isNull = NULL_COLUMN.matcher(segment);
            while (isNull.find()) {
                forbidden.add(isNull.group(1));
            }
            required.removeAll(forbidden);
            result.put(anchor.group(1), new Clause(required, forbidden));
        }
        return result;
    }

    /**
     * 一条形状约束里的一个分支：哪些列必须有值、哪些列必须为空。
     *
     * @param required  必须有值的列
     * @param forbidden 必须为空的列
     */
    private record Clause(Set<String> required, Set<String> forbidden) {}

    private static List<Set<String>> subsets(List<String> columns) {
        List<Set<String>> all = new ArrayList<>();
        int total = 1 << columns.size();
        for (int mask = 0; mask < total; mask++) {
            Set<String> subset = new LinkedHashSet<>();
            for (int index = 0; index < columns.size(); index++) {
                if ((mask & (1 << index)) != 0) {
                    subset.add(columns.get(index));
                }
            }
            all.add(subset);
        }
        return all;
    }

    private static Set<String> inList(String constraintName) {
        Matcher list = IN_LIST.matcher(latestBlock(constraintName));
        assertThat(list.find()).as("%s 不是 IN (...) 形态", constraintName).isTrue();
        return quoted(list.group(1));
    }

    private static Set<String> quoted(String text) {
        Matcher quoted = QUOTED.matcher(text);
        Set<String> values = new LinkedHashSet<>();
        while (quoted.find()) {
            values.add(quoted.group(1));
        }
        assertThat(values).as("没有解析出任何单引号字面量：%s", text).isNotEmpty();
        return values;
    }

    /**
     * 取某表某列的 {@code varchar(n)} / {@code char(n)} 宽度。
     *
     * @param table  表名（含 schema）
     * @param column 列名
     * @return 宽度
     */
    private static int columnWidth(String table, String column) {
        String sql = read(V1200);
        int tableStart = sql.indexOf("CREATE TABLE " + table + " (");
        assertThat(tableStart).as("找不到建表语句 %s", table).isNotNegative();
        int tableEnd = sql.indexOf("CREATE TABLE ", tableStart + 1);
        String ddl = tableEnd < 0 ? sql.substring(tableStart) : sql.substring(tableStart, tableEnd);

        Matcher matcher =
                Pattern.compile("\\b" + Pattern.quote(column) + "\\s+(?:varchar|char)\\((\\d+)\\)")
                        .matcher(ddl);
        assertThat(matcher.find()).as("%s.%s 不是定长/变长字符串列", table, column).isTrue();
        return Integer.parseInt(matcher.group(1));
    }

    /**
     * 执行一次构造 / 调用，返回是否被接受。
     *
     * <p>⚠️ 本模块的值对象有两种拒绝方式：{@link NexoraException}（聚合）与
     * {@link IllegalArgumentException}（record 值对象）—— 两者都算「拒绝」，
     * 其余异常（NPE、ClassCast…）必须**冒出来**，不能被吞成 {@code false}。
     *
     * @param action 动作
     * @return 被接受返回 {@code true}
     */
    private static boolean accepts(Runnable action) {
        try {
            action.run();
            return true;
        } catch (NexoraException | IllegalArgumentException rejected) {
            return false;
        }
    }

    /**
     * 截取某个约束<strong>最后一次定义</strong>的语句块。
     *
     * @param constraintName 约束名
     * @return 约束片段
     */
    private static String latestBlock(String constraintName) {
        List<String> found = blocks(constraintName);
        assertThat(found).as("所有迁移里都找不到约束 %s", constraintName).isNotEmpty();
        return found.get(found.size() - 1);
    }

    /**
     * 取某个约束名的<strong>全部</strong>定义块。
     *
     * @param constraintName 约束名
     * @return 按出现顺序的块列表
     */
    private static List<String> blocks(String constraintName) {
        Pattern marker =
                Pattern.compile(
                        "(?<!ON\\s)(?<!DROP\\s)CONSTRAINT\\s+"
                                + Pattern.quote(constraintName) + "\\b");
        List<String> found = new ArrayList<>();
        for (String migration : MIGRATIONS) {
            String sql = read(migration);
            Matcher matcher = marker.matcher(sql);
            while (matcher.find()) {
                int start = matcher.start();
                // ⚠️ 块必须在**语句边界**截断，不能只截到下一个 CONSTRAINT：
                //    同表里最后一条约束之后紧跟着 COMMENT ON ...（含中文单引号文本），
                //    那些字面量会被 quoted() 当成约束清单（M20 踩过）。
                found.add(sql.substring(start, statementEnd(sql, start)));
            }
        }
        return found;
    }

    /**
     * 找出一条约束语句的结束位置（{@code ;} 与下一个 {@code CONSTRAINT} 取近者）。
     *
     * @param sql   迁移全文
     * @param start 约束起点
     * @return 结束下标（不含）
     */
    private static int statementEnd(String sql, int start) {
        int semicolon = sql.indexOf(';', start);
        int nextConstraint = sql.indexOf("CONSTRAINT ", start + 1);
        int end = sql.length();
        if (semicolon >= 0) {
            end = semicolon;
        }
        if (nextConstraint >= 0 && nextConstraint < end) {
            end = nextConstraint;
        }
        return end;
    }

    private static String read(String resource) {
        try (InputStream in =
                MonitorEnumConsistencyTest.class
                        .getClassLoader()
                        .getResourceAsStream(resource)) {
            assertThat(in).as("测试类路径上找不到 %s", resource).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    private static <E extends Enum<E>> Set<String> names(E[] values) {
        return Arrays.stream(values)
                .map(Enum::name)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
