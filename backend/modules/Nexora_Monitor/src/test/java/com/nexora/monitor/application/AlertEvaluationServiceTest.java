package com.nexora.monitor.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.monitor.domain.model.Alert;
import com.nexora.monitor.domain.model.AlertRule;
import com.nexora.monitor.domain.model.AlertSeverity;
import com.nexora.monitor.domain.model.AlertState;
import com.nexora.monitor.domain.model.Comparator;
import com.nexora.monitor.domain.model.Granularity;
import com.nexora.monitor.domain.model.MetricBucket;
import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.model.MetricValue;
import com.nexora.monitor.domain.port.AlertNotifier;
import com.nexora.monitor.domain.port.MetricQueryPort;
import com.nexora.monitor.domain.repository.AlertRepository;
import com.nexora.monitor.domain.repository.AlertRuleRepository;
import com.nexora.monitor.domain.repository.MetricRollupRepository;
import com.nexora.monitor.domain.repository.ProbeRepository;
import com.nexora.monitor.domain.repository.ProbeResultRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link AlertEvaluationService} 的用例（{@code 09-test-plan} §3.2 / §4.4）。
 *
 * <h2>⚠️ 本类的重心：三条「不该发生的事」</h2>
 * <ol>
 *   <li>⚠️⚠️ <strong>「值未知」不推进状态机、不写库</strong>（当成「不满足」会误报恢复）；</li>
 *   <li>⚠️ <strong>沉默期内不通知，但状态照常推进</strong>（否则漏掉中间的变化）；</li>
 *   <li>⚠️ <strong>投递失败不回滚状态</strong>（告警状态是事实，通知是投递）。</li>
 * </ol>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("M12 告警求值（AlertEvaluationService）")
class AlertEvaluationServiceTest {

    private static final long TENANT = 1L;
    private static final long SERVER = 7L;
    private static final Instant NOW = Instant.parse("2026-10-12T04:00:00Z");

    @Mock
    private AlertRuleRepository ruleRepository;

    @Mock
    private AlertRepository alertRepository;

    @Mock
    private ProbeRepository probeRepository;

    @Mock
    private ProbeResultRepository probeResultRepository;

    @Mock
    private MetricQueryPort metricQueryPort;

    @Mock
    private AlertNotifier notifier;

    @Mock
    private MetricRollupRepository rollupRepository;

    private AlertEvaluationService service;

    @BeforeEach
    void setUp() {
        service = new AlertEvaluationService(
                ruleRepository,
                alertRepository,
                probeRepository,
                probeResultRepository,
                metricQueryPort,
                notifier,
                null,
                rollupRepository);
    }

    /** 一条「CPU 使用率 > 90」的规则，去抖 3 次。 */
    private static AlertRule cpuRule() {
        return AlertRule.restore(
                10L, TENANT, "CPU 过高", com.nexora.monitor.domain.model.AlertSource.METRIC,
                MetricKind.CPU_USAGE, Comparator.GT, new BigDecimal("90"),
                null, 3, AlertSeverity.CRITICAL, 0, List.of("EMAIL"), true,
                "t", NOW, "t", NOW, 0L);
    }

    /** 桩：一轮里只有一条启用的规则。 */
    private void stubSingleRule(AlertRule rule) {
        when(ruleRepository.findEnabledBatch(anyLong(), anyInt()))
                .thenReturn(List.of(rule), List.of());
        when(metricQueryPort.serversWithSamples(eq(TENANT), any(), any()))
                .thenReturn(List.of(SERVER));
    }

    /** 桩：某台服务器的最新读数是 {@code value}。 */
    private void stubLatestValue(BigDecimal value) {
        when(metricQueryPort.latest(eq(TENANT), eq(SERVER), any()))
                .thenReturn(Optional.of(new MetricQueryPort.LatestSample(
                        NOW,
                        Map.of(MetricKind.CPU_USAGE,
                                value == null ? MetricValue.unknown() : MetricValue.of(value)))));
    }

    @Test
    @DisplayName("达到阈值 → FIRING 并发通知；计数从 PENDING 累计（去抖）")
    void firesAfterThreshold() {
        AlertRule rule = cpuRule();
        stubSingleRule(rule);
        stubLatestValue(new BigDecimal("95"));
        // 当前是 PENDING、已连续 2 次 → 这一次达到 3 → FIRING。
        Alert pending = Alert.restore(
                1L, TENANT, rule.id(), Alert.serverSubject(SERVER), AlertState.PENDING, 2,
                NOW.minusSeconds(120), null, null, null, null, null, null,
                NOW.minusSeconds(300), NOW, 0L);
        when(alertRepository.findByRuleAndSubject(eq(TENANT), eq(rule.id()), anyString()))
                .thenReturn(Optional.of(pending));
        when(alertRepository.updateWithVersion(any())).thenAnswer(inv -> Optional.of(inv.getArgument(0)));
        when(notifier.notify(any(), any(), any(), any()))
                .thenReturn(new AlertNotifier.NotifyOutcome(true, null));

        int transitioned = service.evaluateAll(NOW);

        assertThat(transitioned).isEqualTo(1);
        assertThat(pending.state()).isEqualTo(AlertState.FIRING);
        assertThat(pending.startedAt()).as("进入 FIRING 才置位").isNotNull();
        verify(notifier).notify(any(), any(), eq(AlertNotifier.AlertEventKind.FIRED), any());
        // ⚠️ 成功投递后要记「上次成功通知的时刻」—— 它是防重复通知的**持久证据**。
        assertThat(pending.notifiedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("⚠️⚠️ 「值未知」→ **原地不动、不写库、不通知**")
    void unknownValueDoesNotAdvance() {
        AlertRule rule = cpuRule();
        stubSingleRule(rule);
        // 读数「未知」（采不到）—— 不是 0，也不是「不满足」。
        stubLatestValue(null);
        Alert pending = Alert.restore(
                1L, TENANT, rule.id(), Alert.serverSubject(SERVER), AlertState.PENDING, 2,
                NOW.minusSeconds(120), null, null, null, null, null, null,
                NOW.minusSeconds(300), NOW, 0L);
        when(alertRepository.findByRuleAndSubject(eq(TENANT), eq(rule.id()), anyString()))
                .thenReturn(Optional.of(pending));

        int transitioned = service.evaluateAll(NOW);

        assertThat(transitioned).isZero();
        assertThat(pending.state()).as("采不到不能读成「已恢复」").isEqualTo(AlertState.PENDING);
        assertThat(pending.consecutiveBreaches())
                .as("清零会让一次采不到把攒够的去抖窗口悄悄重置")
                .isEqualTo(2);
        // ⚠️ **一次库都不写**（既省 UPDATE，也不把版本号白白推高）。
        verify(alertRepository, never()).updateWithVersion(any());
        verify(notifier, never()).notify(any(), any(), any(), any());
    }

    @Test
    @DisplayName("⚠️ 沉默期内：**状态照常推进**，但不通知")
    void silencedStillTransitionsButDoesNotNotify() {
        AlertRule rule = cpuRule();
        stubSingleRule(rule);
        stubLatestValue(new BigDecimal("95"));
        Alert pending = Alert.restore(
                1L, TENANT, rule.id(), Alert.serverSubject(SERVER), AlertState.PENDING, 2,
                NOW.minusSeconds(120), null, null, null, null, null, null,
                NOW.minusSeconds(300), NOW, 0L);
        pending.silence(60, NOW);
        when(alertRepository.findByRuleAndSubject(eq(TENANT), eq(rule.id()), anyString()))
                .thenReturn(Optional.of(pending));
        when(alertRepository.updateWithVersion(any())).thenAnswer(inv -> Optional.of(inv.getArgument(0)));

        int transitioned = service.evaluateAll(NOW);

        assertThat(transitioned).as("状态照常推进").isEqualTo(1);
        assertThat(pending.state()).isEqualTo(AlertState.FIRING);
        verify(notifier, never()).notify(any(), any(), any(), any());
    }

    @Test
    @DisplayName("⚠️⚠️ 投递失败**不回滚状态**（告警状态是事实，通知是投递）")
    void deliveryFailureDoesNotRollBack() {
        AlertRule rule = cpuRule();
        stubSingleRule(rule);
        stubLatestValue(new BigDecimal("95"));
        Alert pending = Alert.restore(
                1L, TENANT, rule.id(), Alert.serverSubject(SERVER), AlertState.PENDING, 2,
                NOW.minusSeconds(120), null, null, null, null, null, null,
                NOW.minusSeconds(300), NOW, 0L);
        when(alertRepository.findByRuleAndSubject(eq(TENANT), eq(rule.id()), anyString()))
                .thenReturn(Optional.of(pending));
        when(alertRepository.updateWithVersion(any())).thenAnswer(inv -> Optional.of(inv.getArgument(0)));
        when(notifier.notify(any(), any(), any(), any()))
                .thenReturn(new AlertNotifier.NotifyOutcome(false, "RECIPIENTS_MISSING"));

        int transitioned = service.evaluateAll(NOW);

        assertThat(transitioned).isEqualTo(1);
        assertThat(pending.state()).as("投递失败不能把状态改回去").isEqualTo(AlertState.FIRING);
        assertThat(pending.notifiedAt()).as("没送到就不该记「已通知」").isNull();
    }

    @Test
    @DisplayName("⚠️ 条件不满足且当前是 OK → 无变化（不写库）")
    void healthyStaysPut() {
        AlertRule rule = cpuRule();
        stubSingleRule(rule);
        stubLatestValue(new BigDecimal("10"));
        Alert ok = Alert.restore(
                1L, TENANT, rule.id(), Alert.serverSubject(SERVER), AlertState.OK, 0,
                null, null, null, null, null, null, null, NOW.minusSeconds(300), NOW, 0L);
        when(alertRepository.findByRuleAndSubject(eq(TENANT), eq(rule.id()), anyString()))
                .thenReturn(Optional.of(ok));

        assertThat(service.evaluateAll(NOW)).isZero();
        verify(alertRepository, never()).updateWithVersion(any());
    }

    @Test
    @DisplayName("首次求值：告警不存在时**新建一条 OK**，然后按条件推进")
    void createsAlertOnFirstEvaluation() {
        AlertRule rule = cpuRule();
        stubSingleRule(rule);
        stubLatestValue(new BigDecimal("10"));
        when(alertRepository.findByRuleAndSubject(eq(TENANT), eq(rule.id()), anyString()))
                .thenReturn(Optional.empty());
        when(alertRepository.insert(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.evaluateAll(NOW)).isZero();
        verify(alertRepository).insert(any(Alert.class));
    }

    @Test
    @DisplayName("指定 serverId 的指标规则只对目标服务器求值，不扫描全租户服务器")
    void scopedMetricRuleEvaluatesOnlyTargetServer() {
        long targetServerId = 42L;
        AlertRule scopedRule = AlertRule.restore(
                11L, TENANT, "核心机 CPU 过高", com.nexora.monitor.domain.model.AlertSource.METRIC,
                MetricKind.CPU_USAGE, Comparator.GT, new BigDecimal("85"),
                null, targetServerId, "https://wiki.internal/runbooks/cpu",
                1, AlertSeverity.CRITICAL, 0, List.of("EMAIL"), true,
                "t", NOW, "t", NOW, 0L);
        when(ruleRepository.findEnabledBatch(anyLong(), anyInt()))
                .thenReturn(List.of(scopedRule), List.of());
        when(metricQueryPort.latest(eq(TENANT), eq(targetServerId), any()))
                .thenReturn(Optional.of(new MetricQueryPort.LatestSample(
                        NOW, Map.of(MetricKind.CPU_USAGE, MetricValue.of(new BigDecimal("92"))))));
        Alert ok = Alert.restore(
                2L, TENANT, scopedRule.id(), Alert.serverSubject(targetServerId), AlertState.OK, 0,
                null, null, null, null, null, null, null, NOW.minusSeconds(300), NOW, 0L);
        when(alertRepository.findByRuleAndSubject(
                eq(TENANT), eq(scopedRule.id()), eq(Alert.serverSubject(targetServerId))))
                .thenReturn(Optional.of(ok));
        when(alertRepository.updateWithVersion(any())).thenAnswer(inv -> Optional.of(inv.getArgument(0)));

        int transitioned = service.evaluateAll(NOW);

        assertThat(transitioned).isEqualTo(1);
        assertThat(ok.state()).isEqualTo(AlertState.PENDING);
        verify(metricQueryPort, never()).serversWithSamples(anyLong(), any(), any());
        verify(metricQueryPort).latest(eq(TENANT), eq(targetServerId), any());
    }

    @Test
    @DisplayName("多维指标（DISK_USED）按维度取最新聚合桶独立求值，只触发超阈值的挂载点")
    void dimensionalMetricEvaluatesEachDimensionIndependently() {
        AlertRule diskRule = AlertRule.restore(
                12L, TENANT, "磁盘已用过高", com.nexora.monitor.domain.model.AlertSource.METRIC,
                MetricKind.DISK_USED, Comparator.GT, new BigDecimal("800000"),
                null, SERVER, null,
                1, AlertSeverity.WARNING, 0, List.of("EMAIL"), true,
                "t", NOW, "t", NOW, 0L);
        when(ruleRepository.findEnabledBatch(anyLong(), anyInt()))
                .thenReturn(List.of(diskRule), List.of());
        long bucketStart = NOW.getEpochSecond() - (NOW.getEpochSecond() % Granularity.M5.seconds());
        when(rollupRepository.findLatestByDimension(
                eq(TENANT), eq(SERVER), eq(MetricKind.DISK_USED), eq(Granularity.M5), any()))
                .thenReturn(Map.of(
                        "/", new MetricBucket(
                                bucketStart, new BigDecimal("400000"),
                                new BigDecimal("390000"), new BigDecimal("410000"), 5),
                        "/data", new MetricBucket(
                                bucketStart, new BigDecimal("950000"),
                                new BigDecimal("920000"), new BigDecimal("960000"), 5)));

        Alert rootAlert = Alert.restore(
                10L, TENANT, diskRule.id(), Alert.serverSubject(SERVER, "/"), AlertState.OK, 0,
                null, null, null, null, null, null, null, NOW.minusSeconds(300), NOW, 0L);
        Alert dataAlert = Alert.restore(
                11L, TENANT, diskRule.id(), Alert.serverSubject(SERVER, "/data"),
                AlertState.PENDING, 1, NOW.minusSeconds(60), null, null, null, null, null, null,
                NOW.minusSeconds(300), NOW, 0L);
        when(alertRepository.findByRuleAndSubject(
                eq(TENANT), eq(diskRule.id()), eq(Alert.serverSubject(SERVER, "/"))))
                .thenReturn(Optional.of(rootAlert));
        when(alertRepository.findByRuleAndSubject(
                eq(TENANT), eq(diskRule.id()), eq(Alert.serverSubject(SERVER, "/data"))))
                .thenReturn(Optional.of(dataAlert));
        when(alertRepository.updateWithVersion(any()))
                .thenAnswer(inv -> Optional.of(inv.getArgument(0)));
        when(notifier.notify(any(), any(), any(), any()))
                .thenReturn(new AlertNotifier.NotifyOutcome(true, null));

        int transitioned = service.evaluateAll(NOW);

        assertThat(transitioned).isEqualTo(1);
        assertThat(rootAlert.state()).isEqualTo(AlertState.OK);
        assertThat(dataAlert.state()).isEqualTo(AlertState.FIRING);
        verify(notifier).notify(any(), eq(dataAlert), eq(AlertNotifier.AlertEventKind.FIRED), any());
        verify(metricQueryPort, never()).latest(anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("超长多维挂载点路径构造 subjectKey 时安全截断且不超过 64 字符")
    void longDimensionSubjectKeyStaysWithinMaxLength() {
        String longMount = "/var/lib/kubelet/pods/12345678-90ab-cdef-1234-567890abcdef/volumes/data";
        String key = Alert.serverSubject(SERVER, longMount);
        assertThat(key.length()).isLessThanOrEqualTo(Alert.SUBJECT_KEY_MAX_LENGTH);
        assertThat(key).startsWith("server:7:");
        assertThat(Alert.serverSubject(SERVER, longMount + "-2")).isNotEqualTo(key);
    }
}
