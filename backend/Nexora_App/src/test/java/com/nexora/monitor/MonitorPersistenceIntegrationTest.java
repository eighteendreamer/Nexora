package com.nexora.monitor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.domain.model.Alert;
import com.nexora.monitor.domain.model.AlertRule;
import com.nexora.monitor.domain.model.AlertSeverity;
import com.nexora.monitor.domain.model.AlertState;
import com.nexora.monitor.domain.model.Comparator;
import com.nexora.monitor.domain.model.Granularity;
import com.nexora.monitor.domain.model.MetricBucket;
import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.model.MetricRollup;
import com.nexora.monitor.domain.model.Probe;
import com.nexora.monitor.domain.model.ProbeKind;
import com.nexora.monitor.domain.model.ProbeResult;
import com.nexora.monitor.domain.repository.AlertRepository;
import com.nexora.monitor.domain.repository.AlertRuleRepository;
import com.nexora.monitor.domain.repository.MetricRollupRepository;
import com.nexora.monitor.domain.repository.ProbeRepository;
import com.nexora.monitor.domain.repository.ProbeResultRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * M12 持久化层的集成测试（{@code 09-test-plan.md} §4.1 / §4.2 / §4.3）。
 *
 * <h2>⚠️ 本类刻意不加类级 {@code @Transactional}</h2>
 * <p>它要在一个类里测<strong>多条 CHECK 违例</strong>：类级事务下，一次违例会让
 * PostgreSQL 把整个事务标成 <strong>aborted</strong>，后续语句全部失败 ——
 * 表现成「第一个违例用例过了、后面全 ERROR」，极易误读成「被测代码坏了」
 * （{@code MEMORY.md} 2.10）。
 *
 * <h2>⚠️ 库层 CHECK 只能用<u>原生 SQL</u> 测</h2>
 * <p>仓储只能写出<strong>合法</strong>对象（聚合的构造器已经把规则挡在前面）——
 * 「CHECK 真的在拦」必须<strong>绕开领域层</strong>才测得出来。
 * 而那正是这些约束存在的意义：<strong>挡住绕过领域层的写</strong>。
 *
 * <h2>⚠️ 本类同时验证四件「只有集成测试能验证」的事</h2>
 * <ol>
 *   <li><strong>{@code V1200} 真的应用到了真实库</strong>（此前只在临时 schema 验过）；</li>
 *   <li><strong>幂等 upsert</strong>（{@code ON CONFLICT ... DO UPDATE}）——
 *       ⚠️ 上一轮只做了 psql 层面的实测，<strong>这是那个已知未覆盖项的补上</strong>；</li>
 *   <li><strong>数组列的往返</strong>（{@code alert_rule.channels varchar(16)[]}
 *       + 从 Core 上提的 {@code StringArrayTypeHandler}，TD-13）；</li>
 *   <li><strong>「采了 N 次但一次也没读到」是合法行</strong>（{@code ck_rollup_empty_bucket}
 *       的<strong>单向</strong>语义 —— 2026-10-11 更正的设计结论）。</li>
 * </ol>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@DisplayName("M12 持久化层（09-test-plan §4.1 形状不变式 + §4.2 租户隔离 + 幂等 upsert）")
class MonitorPersistenceIntegrationTest extends AbstractIntegrationTest {

    /** 主测试租户。 */
    private static final long TENANT = 9_930_001L;

    /** 第二个租户（跨租户用例用）。 */
    private static final long OTHER_TENANT = 9_930_002L;

    /** 测试服务器。 */
    private static final long SERVER = 9_930_101L;

    /** 另一个测试服务器（跨租户用例用）。 */
    private static final long OTHER_SERVER = 9_930_102L;

    private static final Instant AT = Instant.parse("2026-10-12T04:00:00Z");

    private static final long BUCKET =
            Granularity.M5.alignDown(AT.getEpochSecond());

    @Autowired
    private MetricRollupRepository rollupRepository;

    @Autowired
    private ProbeRepository probeRepository;

    @Autowired
    private ProbeResultRepository probeResultRepository;

    @Autowired
    private AlertRuleRepository ruleRepository;

    @Autowired
    private AlertRepository alertRepository;

    @Autowired
    private JdbcTemplate jdbc;

    /**
     * ⚠️ 清理顺序<strong>先子后父</strong>：{@code alert} 引用 {@code alert_rule}，
     * {@code probe_result} 引用 {@code probe} —— 顺序错会在 {@code @AfterEach} 报外键错，
     * 表现成「整类 ERROR」，极易误读成「被测代码坏了」（{@code MEMORY.md} 2.10）。
     */
    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM observability.alert WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
        jdbc.update(
                "DELETE FROM observability.alert_rule WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
        jdbc.update(
                "DELETE FROM observability.probe_result WHERE tenant_id IN (?, ?)",
                TENANT, OTHER_TENANT);
        jdbc.update("DELETE FROM observability.probe WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
        jdbc.update(
                "DELETE FROM observability.metric_rollup WHERE tenant_id IN (?, ?)",
                TENANT, OTHER_TENANT);
    }

    /** 造一个 M5 桶。 */
    private static MetricBucket bucket(String avg, int sampleCount) {
        BigDecimal value = new BigDecimal(avg);
        return new MetricBucket(BUCKET, value, value, value, sampleCount);
    }

    /** 造一个聚合桶（带坐标）。 */
    private static MetricRollup rollup(long tenantId, long serverId, String avg, int count) {
        return new MetricRollup(
                tenantId, serverId, MetricKind.CPU_USAGE, "", Granularity.M5, bucket(avg, count));
    }

    @Nested
    @DisplayName("⭐ 幂等 upsert（上一轮标为「未覆盖」的那一项）")
    class IdempotentUpsert {

        @Test
        @DisplayName("同一个桶写两次 → 只有一行，且值被**覆盖**")
        void upsertIsIdempotent() {
            rollupRepository.upsertAll(List.of(rollup(TENANT, SERVER, "20.0", 3)));
            rollupRepository.upsertAll(List.of(rollup(TENANT, SERVER, "99.0", 7)));

            List<MetricBucket> series = rollupRepository.findSeries(
                    TENANT, SERVER, MetricKind.CPU_USAGE, "", Granularity.M5,
                    AT.minusSeconds(600), AT.plusSeconds(600));

            assertThat(series).as("唯一约束 + ON CONFLICT 让两次写只留一行").hasSize(1);
            assertThat(series.get(0).avg()).isEqualByComparingTo("99.0");
            assertThat(series.get(0).sampleCount()).isEqualTo(7);
        }

        @Test
        @DisplayName("重复写**同一个值**也得到一行（幂等的真正含义）")
        void repeatedIdenticalWriteIsIdempotent() {
            MetricRollup same = rollup(TENANT, SERVER, "20.0", 3);
            rollupRepository.upsertAll(List.of(same));
            rollupRepository.upsertAll(List.of(same));
            rollupRepository.upsertAll(List.of(same));

            Long rows = jdbc.queryForObject(
                    "SELECT count(*) FROM observability.metric_rollup WHERE tenant_id = ? AND server_id = ?",
                    Long.class, TENANT, SERVER);
            assertThat(rows).isEqualTo(1L);
        }

        @Test
        @DisplayName("空集合是合法的空操作（不是语法错误）")
        void emptyIsNoOp() {
            rollupRepository.upsertAll(List.of());

            Long rows = jdbc.queryForObject(
                    "SELECT count(*) FROM observability.metric_rollup WHERE tenant_id = ?",
                    Long.class, TENANT);
            assertThat(rows).isZero();
        }

        @Test
        @DisplayName("不同 dimension 是**不同的桶**（挂载点 / 网卡各成一条序列）")
        void dimensionSeparatesSeries() {
            rollupRepository.upsertAll(List.of(
                    new MetricRollup(TENANT, SERVER, MetricKind.DISK_USED, "/",
                            Granularity.M5, bucket("100", 3)),
                    new MetricRollup(TENANT, SERVER, MetricKind.DISK_USED, "/data",
                            Granularity.M5, bucket("900", 3))));

            List<MetricBucket> root = rollupRepository.findSeries(
                    TENANT, SERVER, MetricKind.DISK_USED, "/", Granularity.M5,
                    AT.minusSeconds(600), AT.plusSeconds(600));
            List<MetricBucket> data = rollupRepository.findSeries(
                    TENANT, SERVER, MetricKind.DISK_USED, "/data", Granularity.M5,
                    AT.minusSeconds(600), AT.plusSeconds(600));

            assertThat(root).hasSize(1);
            assertThat(data).hasSize(1);
            assertThat(root.get(0).avg()).as("两个维度**不混**").isNotEqualByComparingTo(data.get(0).avg());
        }
    }

    @Nested
    @DisplayName("⚠️ 库层 CHECK（只能绕开领域层才测得出来）")
    class DatabaseConstraints {

        /** 原生 SQL 插一行（绕开聚合的构造器校验）。 */
        private void insertRaw(Integer sampleCount, String avg) {
            jdbc.update(
                    "INSERT INTO observability.metric_rollup"
                            + " (tenant_id, server_id, metric_kind, granularity, dimension,"
                            + "  bucket_start, value_avg, sample_count, created_at, updated_at)"
                            + " VALUES (?, ?, 'CPU_USAGE', 'M5', '', to_timestamp(?), ?, ?, now(), now())",
                    TENANT, SERVER, BUCKET, avg == null ? null : new BigDecimal(avg), sampleCount);
        }

        @Test
        @DisplayName("⚠️⚠️ 「采了 3 次但一次也没读到」**合法**（单向约束 —— 2026-10-11 更正的设计结论）")
        void unreadableBucketIsLegal() {
            insertRaw(3, null);

            Long rows = jdbc.queryForObject(
                    "SELECT count(*) FROM observability.metric_rollup"
                            + " WHERE tenant_id = ? AND sample_count = 3 AND value_avg IS NULL",
                    Long.class, TENANT);
            assertThat(rows)
                    .as("双向等值会把它禁掉 —— 而那正是「采不到」与「心跳没跑」唯一的区别")
                    .isEqualTo(1L);
        }

        @Test
        @DisplayName("「没有样本却带着值」被拒（另一个方向仍然要拦）")
        void noSamplesWithValueIsRejected() {
            assertThatThrownBy(() -> insertRaw(0, "5"))
                    .hasMessageContaining("ck_rollup_empty_bucket");
        }

        @Test
        @DisplayName("未对齐的桶起点被拒（用 epoch 取模，与时区无关）")
        void misalignedBucketIsRejected() {
            assertThatThrownBy(() -> jdbc.update(
                            "INSERT INTO observability.metric_rollup"
                                    + " (tenant_id, server_id, metric_kind, granularity, dimension,"
                                    + "  bucket_start, value_avg, sample_count, created_at, updated_at)"
                                    + " VALUES (?, ?, 'CPU_USAGE', 'M5', '', to_timestamp(? + 7), 5, 1,"
                                    + "  now(), now())",
                            TENANT, SERVER, BUCKET))
                    .hasMessageContaining("ck_rollup_bucket_aligned");
        }
    }

    @Nested
    @DisplayName("⭐ 数组列的往返（TD-13 上提后的 StringArrayTypeHandler）")
    class ArrayColumn {

        /** 造一条 PROBE 规则。 */
        private AlertRule probeRule(String name, List<String> channels) {
            return new AlertRule(
                    TENANT, name, 9_930_201L, 3, AlertSeverity.CRITICAL, 0, channels, "tester", AT);
        }

        @Test
        @DisplayName("channels 原样往返（varchar(16)[] ↔ List<String>）")
        void channelsRoundTrip() {
            AlertRule saved = ruleRepository.insert(probeRule("渠道往返", List.of("EMAIL", "SMS")));

            AlertRule reloaded = ruleRepository.findById(TENANT, saved.id()).orElseThrow();

            assertThat(reloaded.channels()).containsExactly("EMAIL", "SMS");
        }

        @Test
        @DisplayName("⚠️ 单元素数组也要往返正确（数组与标量的绑定方式不同）")
        void singleElementArray() {
            AlertRule saved = ruleRepository.insert(probeRule("单渠道", List.of("WEBHOOK")));

            assertThat(ruleRepository.findById(TENANT, saved.id()).orElseThrow().channels())
                    .containsExactly("WEBHOOK");
        }

        @Test
        @DisplayName("⚠️ 重复渠道**库层拦不住** —— 只能靠领域层（如实断言这条限制）")
        void duplicateChannelsAreRejectedByDomainNotDatabase() {
            // 领域层：构造器拒绝。
            assertThatThrownBy(() -> probeRule("重复", List.of("EMAIL", "EMAIL")))
                    .isInstanceOf(NexoraException.class);

            // 库层：绕开领域层直接插，**插得进去** —— 这正是领域层那道校验的意义。
            jdbc.update(
                    "INSERT INTO observability.alert_rule"
                            + " (tenant_id, name, source, probe_id, consecutive_breaches, severity,"
                            + "  channels, enabled, version, created_at, updated_at)"
                            + " VALUES (?, '绕开领域层', 'PROBE', ?, 3, 'WARNING',"
                            + "  ARRAY['EMAIL','EMAIL'], true, 0, now(), now())",
                    TENANT, 9_930_201L);
            Long rows = jdbc.queryForObject(
                    "SELECT count(*) FROM observability.alert_rule"
                            + " WHERE tenant_id = ? AND name = '绕开领域层'",
                    Long.class, TENANT);
            assertThat(rows).as("PG 不允许 CHECK 里写子查询 → 库层写不出「数组无重复」").isEqualTo(1L);
        }
    }

    @Nested
    @DisplayName("租户隔离与乐观锁")
    class IsolationAndVersion {

        @Test
        @DisplayName("跨租户查不到（`不存在` 与 `不属于本租户` **刻意不区分**）")
        void crossTenantInvisible() {
            Probe probe = probeRepository.insert(new Probe(
                    TENANT, SERVER, ProbeKind.TCP, "db.internal:5432", 60, 5000, 3, "tester", AT));

            assertThat(probeRepository.findById(OTHER_TENANT, probe.id())).isEmpty();
            assertThat(probeRepository.findById(TENANT, probe.id())).isPresent();
        }

        @Test
        @DisplayName("⚠️ 唯一索引用 COALESCE(server_id, 0) —— HTTP 目标（serverId 为 null）也能去重")
        void httpProbeDeduplicatesDespiteNullServer() {
            probeRepository.insert(new Probe(
                    TENANT, null, ProbeKind.HTTP, "https://example.com/health", 60, 5000, 3,
                    "tester", AT));

            assertThat(probeRepository.existsTarget(
                            TENANT, ProbeKind.HTTP, null, "https://example.com/health"))
                    .as("可空列直接进唯一索引会让去重完全失效 —— 表达式索引才是防线")
                    .isTrue();
            // 库层也真的拦（不是只有预检在拦）。
            assertThatThrownBy(() -> probeRepository.insert(new Probe(
                            TENANT, null, ProbeKind.HTTP, "https://example.com/health", 60, 5000, 3,
                            "tester", AT)))
                    .hasMessageContaining("uk_probe_target");
        }

        @Test
        @DisplayName("乐观锁：用旧版本更新返回空（不是抛异常、也不是覆盖）")
        void staleVersionReturnsEmpty() {
            Probe probe = probeRepository.insert(new Probe(
                    TENANT, SERVER, ProbeKind.TCP, "db.internal:5432", 60, 5000, 3, "tester", AT));
            Probe stale = probeRepository.findById(TENANT, probe.id()).orElseThrow();

            // 第一次更新成功（版本 0 → 1）。
            Probe first = probeRepository.findById(TENANT, probe.id()).orElseThrow();
            first.update(SERVER, "db.internal:5433", 60, 5000, 3, "tester", AT);
            assertThat(probeRepository.updateWithVersion(first)).isPresent();

            // ⚠️ 用**已经过时**的那个副本再更新 → 版本对不上 → 空。
            stale.update(SERVER, "db.internal:5434", 60, 5000, 3, "tester", AT);
            assertThat(probeRepository.updateWithVersion(stale)).isEmpty();

            // ⚠️ 且库里的值**没有被改**（不能只断言返回值）。
            assertThat(probeRepository.findById(TENANT, probe.id()).orElseThrow().target().value())
                    .isEqualTo("db.internal:5433");
        }

        @Test
        @DisplayName("insert 必须回填数据库生成的标识（否则调用方什么也干不了）")
        void insertBackfillsId() {
            Probe probe = probeRepository.insert(new Probe(
                    TENANT, SERVER, ProbeKind.TCP, "db.internal:5432", 60, 5000, 3, "tester", AT));

            assertThat(probe.id()).isNotNull();
        }
    }

    @Nested
    @DisplayName("探测记录（只追加 + 批量取「上次探测时刻」）")
    class ProbeResults {

        @Test
        @DisplayName("记录倒序返回，且 success ⇔ 无 failureReason 的双向形状由领域层与库层各守一道")
        void resultsAreAppendedAndOrdered() {
            Probe probe = probeRepository.insert(new Probe(
                    TENANT, SERVER, ProbeKind.TCP, "db.internal:5432", 60, 5000, 3, "tester", AT));
            probeResultRepository.insert(ProbeResult.success(TENANT, probe.id(), AT, 12, null));
            probeResultRepository.insert(ProbeResult.failure(
                    TENANT, probe.id(), AT.plusSeconds(60), 5000, null, "TIMEOUT"));

            List<ProbeResult> page =
                    probeResultRepository.findPage(TENANT, probe.id(), 0, 10);

            assertThat(page).hasSize(2);
            assertThat(page.get(0).probedAt()).as("倒序：最近的在前").isAfter(page.get(1).probedAt());
            assertThat(page.get(0).success()).isFalse();
            assertThat(page.get(0).failureReason()).isEqualTo("TIMEOUT");
        }

        @Test
        @DisplayName("⚠️ 从未探过的探测项**不在** lastProbedAt 的结果里（聚合函数对空组不产出行）")
        void neverProbedIsAbsentFromBatch() {
            Probe probed = probeRepository.insert(new Probe(
                    TENANT, SERVER, ProbeKind.TCP, "a.internal:1", 60, 5000, 3, "tester", AT));
            Probe never = probeRepository.insert(new Probe(
                    TENANT, SERVER, ProbeKind.TCP, "b.internal:2", 60, 5000, 3, "tester", AT));
            probeResultRepository.insert(ProbeResult.success(TENANT, probed.id(), AT, 5, null));

            Map<Long, Instant> last = probeResultRepository.lastProbedAt(
                    TENANT, List.of(probed.id(), never.id()));

            assertThat(last).containsKey(probed.id());
            assertThat(last)
                    .as("调用方必须把「不在 Map 里」当成「还没探过」，而不是「探于 0 时刻」")
                    .doesNotContainKey(never.id());
        }

        @Test
        @DisplayName("空集合不发出 `IN ()`（那是语法错误，不是「匹配零行」）")
        void emptyProbeIdsReturnsEmptyMap() {
            assertThat(probeResultRepository.lastProbedAt(TENANT, List.of())).isEmpty();
        }

        @Test
        @DisplayName("失败记录必须带原因（库层双向形状）")
        void failureWithoutReasonIsRejectedByDatabase() {
            Probe probe = probeRepository.insert(new Probe(
                    TENANT, SERVER, ProbeKind.TCP, "db.internal:5432", 60, 5000, 3, "tester", AT));

            assertThatThrownBy(() -> jdbc.update(
                            "INSERT INTO observability.probe_result"
                                    + " (tenant_id, probe_id, probed_at, success, latency_ms)"
                                    + " VALUES (?, ?, now(), false, 5000)",
                            TENANT, probe.id()))
                    .hasMessageContaining("ck_probe_result_shape");
        }
    }

    @Nested
    @DisplayName("告警状态机与库层形状")
    class Alerts {

        @Test
        @DisplayName("状态推进后时间戳一起落库（状态 ⇔ 时间戳的一致性是**双向**的）")
        void stateShapeRoundTrip() {
            AlertRule rule = ruleRepository.insert(new AlertRule(
                    TENANT, "CPU 过高", MetricKind.CPU_USAGE, Comparator.GT,
                    new BigDecimal("90"), 3, AlertSeverity.CRITICAL, 0,
                    List.of("EMAIL"), "tester", AT));
            Alert alert = alertRepository.insert(
                    new Alert(TENANT, rule.id(), Alert.serverSubject(SERVER), AT));

            // OK → PENDING（1 次不满足）
            alert.transitionTo(AlertState.PENDING, 1, AT.plusSeconds(60));
            alertRepository.updateWithVersion(alert);

            Alert reloaded = alertRepository
                    .findByRuleAndSubject(TENANT, rule.id(), Alert.serverSubject(SERVER))
                    .orElseThrow();
            assertThat(reloaded.state()).isEqualTo(AlertState.PENDING);
            assertThat(reloaded.consecutiveBreaches()).isEqualTo(1);
            assertThat(reloaded.firstBreachAt()).isNotNull();
            assertThat(reloaded.startedAt()).isNull();

            // PENDING → FIRING（达到阈值）
            reloaded.transitionTo(AlertState.FIRING, 3, AT.plusSeconds(120));
            alertRepository.updateWithVersion(reloaded);

            Alert firing = alertRepository
                    .findByRuleAndSubject(TENANT, rule.id(), Alert.serverSubject(SERVER))
                    .orElseThrow();
            assertThat(firing.state()).isEqualTo(AlertState.FIRING);
            assertThat(firing.startedAt()).isNotNull();
            assertThat(firing.resolvedAt()).isNull();
        }

        @Test
        @DisplayName("按状态分组计数（只含有数据的状态 —— 调用方自己补零）")
        void countByState() {
            AlertRule rule = ruleRepository.insert(new AlertRule(
                    TENANT, "分组计数", MetricKind.CPU_USAGE, Comparator.GT,
                    new BigDecimal("90"), 3, AlertSeverity.WARNING, 0,
                    List.of("EMAIL"), "tester", AT));
            alertRepository.insert(new Alert(TENANT, rule.id(), Alert.serverSubject(1L), AT));

            Map<AlertState, Long> counts = alertRepository.countByState(TENANT);

            assertThat(counts).containsEntry(AlertState.OK, 1L);
            assertThat(counts).doesNotContainKey(AlertState.FIRING);
        }

        @Test
        @DisplayName("⚠️ 一条规则对一个对象只有一条告警（唯一索引）")
        void oneAlertPerRuleAndSubject() {
            AlertRule rule = ruleRepository.insert(new AlertRule(
                    TENANT, "唯一性", MetricKind.CPU_USAGE, Comparator.GT,
                    new BigDecimal("90"), 3, AlertSeverity.WARNING, 0,
                    List.of("EMAIL"), "tester", AT));
            String subject = Alert.serverSubject(SERVER);
            alertRepository.insert(new Alert(TENANT, rule.id(), subject, AT));

            assertThatThrownBy(
                            () -> alertRepository.insert(new Alert(TENANT, rule.id(), subject, AT)))
                    .hasMessageContaining("uk_alert_rule_subject");
        }
    }

    @Nested
    @DisplayName("⭐ 保留期：按租户清理（`00-scope` D9 落地后的形状，用例 522–525）")
    class RetentionPurge {

        /** 造一个「指定时刻」的 M5 桶（自动向下对齐）。 */
        private MetricRollup rollupAt(long tenantId, long serverId, Instant at, String avg) {
            long bucket = Granularity.M5.alignDown(at.getEpochSecond());
            BigDecimal value = new BigDecimal(avg);
            return new MetricRollup(
                    tenantId, serverId, MetricKind.CPU_USAGE, "", Granularity.M5,
                    new MetricBucket(bucket, value, value, value, 1));
        }

        /** 某租户在表里的行数。 */
        private int countFor(long tenantId) {
            Integer n = jdbc.queryForObject(
                    "SELECT count(*) FROM observability.metric_rollup WHERE tenant_id = ?",
                    Integer.class,
                    tenantId);
            return n == null ? 0 : n;
        }

        @Test
        @DisplayName("⚠️⚠️ 522 只清本租户的过期行 —— 另一个租户的**同类过期行不动**")
        void purgeIsPerTenant() {
            Instant old = AT.minus(60, ChronoUnit.DAYS);
            rollupRepository.upsertAll(List.of(
                    rollupAt(TENANT, SERVER, old, "1"),
                    rollupAt(OTHER_TENANT, OTHER_SERVER, old, "2")));

            int deleted = rollupRepository.deleteOlderThan(
                    TENANT, Granularity.M5, AT.minus(30, ChronoUnit.DAYS));

            // ⚠️ 旧的全删实现（不带租户的 `WHERE granularity/bucket_start`）会返回 2
            //    并把另一个租户的过期行一起删掉 —— 本用例钉住的正是这个差异
            //    （`MEMORY.md` 5.10：让两条路径产生不同结果再看观测）。
            assertThat(deleted).isEqualTo(1);
            assertThat(countFor(TENANT)).isZero();
            assertThat(countFor(OTHER_TENANT)).as("另一个租户的同类行不受影响").isEqualTo(1);
        }

        @Test
        @DisplayName("523 未过期的行保留（cutoff 是「现在 − 保留期」，不是「全删」）")
        void freshRowsSurvive() {
            rollupRepository.upsertAll(List.of(
                    rollupAt(TENANT, SERVER, AT.minus(60, ChronoUnit.DAYS), "1"),
                    rollupAt(TENANT, SERVER, AT, "2")));

            int deleted = rollupRepository.deleteOlderThan(
                    TENANT, Granularity.M5, AT.minus(30, ChronoUnit.DAYS));

            assertThat(deleted).isEqualTo(1);
            assertThat(countFor(TENANT)).isEqualTo(1);
        }

        @Test
        @DisplayName("524 ⚠️ 边界：bucket_start 恰好等于 cutoff 的行**不删**（严格 `<`）")
        void exactlyAtCutoffIsKept() {
            rollupRepository.upsertAll(List.of(rollupAt(TENANT, SERVER, AT, "1")));
            Instant cutoff = Instant.ofEpochSecond(Granularity.M5.alignDown(AT.getEpochSecond()));

            int deleted = rollupRepository.deleteOlderThan(TENANT, Granularity.M5, cutoff);

            assertThat(deleted).as("等于不算「早于」").isZero();
            assertThat(countFor(TENANT)).isEqualTo(1);
        }

        @Test
        @DisplayName("525 findTenantIds：去重、升序（同租户多行只出现一次）")
        void findTenantIdsIsDistinctAndSorted() {
            rollupRepository.upsertAll(List.of(
                    rollupAt(OTHER_TENANT, OTHER_SERVER, AT.minus(60, ChronoUnit.DAYS), "2"),
                    rollupAt(TENANT, SERVER, AT.minus(60, ChronoUnit.DAYS), "1"),
                    rollupAt(TENANT, SERVER, AT, "3")));

            List<Long> ids = rollupRepository.findTenantIds();

            // ⚠️ 断言「包含 + 不重复 + 升序」而不是「恰好等于两个租户」：
            //    这是**共享的集成测试库**（可能有别的测试留下的行），
            //    但在本用例内 TENANT 有两行 → 去重后只应出现一次。
            assertThat(ids).contains(TENANT, OTHER_TENANT).doesNotHaveDuplicates().isSorted();
        }
    }
}
