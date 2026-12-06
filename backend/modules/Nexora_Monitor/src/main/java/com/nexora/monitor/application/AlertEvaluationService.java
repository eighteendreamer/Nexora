package com.nexora.monitor.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.domain.model.Alert;
import com.nexora.monitor.domain.model.AlertEvent;
import com.nexora.monitor.domain.model.AlertEventType;
import com.nexora.monitor.domain.model.AlertRule;
import com.nexora.monitor.domain.model.AlertSource;
import com.nexora.monitor.domain.model.AlertState;
import com.nexora.monitor.domain.model.ConditionOutcome;
import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.model.MetricValue;
import com.nexora.monitor.domain.model.ProbeResult;
import com.nexora.monitor.domain.port.AlertNotifier;
import com.nexora.monitor.domain.port.MetricQueryPort;
import com.nexora.monitor.domain.repository.AlertEventRepository;
import com.nexora.monitor.domain.repository.AlertRepository;
import com.nexora.monitor.domain.repository.AlertRuleRepository;
import com.nexora.monitor.domain.repository.ProbeRepository;
import com.nexora.monitor.domain.repository.ProbeResultRepository;
import com.nexora.monitor.domain.service.AlertRuleEvaluator;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/**
 * 告警求值服务（{@code 01-module-design} D107 / D108）——
 * <strong>规则求值 + 状态机推进 + 投递</strong>。
 *
 * <h2>⚠️⚠️ 一条 METRIC 规则适用于<u>每一台</u>服务器</h2>
 * <p>{@code AlertRule} 只有 {@code metricKind} / {@code comparator} / {@code threshold}，
 * <strong>没有 serverId</strong> —— 它是一条<strong>模板</strong>：
 * 对每台服务器各求值一次，各产生一条 {@code Alert}
 * （{@code uk_alert_rule_subject} 保证「一条规则对一个对象只有一条告警」）。
 *
 * <h2>⚠️⚠️ 「值未知」<u>不</u>推进状态机</h2>
 * <p>{@link ConditionOutcome#UNKNOWN} 时本轮<strong>什么都不写</strong> ——
 * 当成「不满足」会**误报恢复**，当成「满足」会**误报触发**
 * （{@code 02} §6.1 与 {@code ConditionOutcome} 的完整论证）。
 *
 * <h2>⚠️ 沉默期内状态<u>照常推进</u>，只是不通知</h2>
 * <p>否则沉默期结束时会<strong>漏掉中间的变化</strong>
 * （例如「响了 → 恢复了」在沉默期内被整个吞掉）。
 *
 * <h2>⚠️⚠️ 投递失败<u>不</u>回滚状态</h2>
 * <p>告警状态是<strong>事实</strong>，通知是<strong>投递</strong>
 * （{@code 01} D110 的降级矩阵）。⚠️ 且失败原因用 M20 的<strong>状态名</strong>记录 ——
 * 不是异常消息（那可能带供应商响应体）。
 *
 * <h2>⚠️ 已登记的局限（如实登记，不冒充已覆盖）</h2>
 * <p>需要维度的指标（磁盘用量 / 网络 / IO）<strong>在「最新一份样本」上没有唯一值</strong>
 * （{@code MetricQueryPort.latest} 对它们返回「未知」）→
 * <strong>这类指标上的告警规则目前求不出结果</strong>，会一直停在「未知」。
 * ⚠️ 补齐它需要「按维度取最新桶」（{@code MetricRollupRepository.findLatest} 目前不带维度）
 * —— 已登记为缺口。
 */
@Service
public class AlertEvaluationService {

    private static final Logger LOG = LoggerFactory.getLogger(AlertEvaluationService.class);

    /** 一轮最多处理多少条规则（游标分页）。 */
    private static final int RULE_BATCH = 100;

    /** 一轮最多处理多少批（防一轮跑太久与下一轮重叠）。 */
    private static final int MAX_RULE_BATCHES = 50;

    /** 判「这个服务器最近有数据」的回看窗口。 */
    private static final long SERVER_WINDOW_SECONDS = 900L;

    private final AlertRuleRepository ruleRepository;
    private final AlertRepository alertRepository;
    private final ProbeRepository probeRepository;
    private final ProbeResultRepository probeResultRepository;
    private final MetricQueryPort metricQueryPort;
    private final AlertNotifier notifier;
    private final AlertEventRepository alertEventRepository;

    /** 兼容单测的六参构造（不记录事件历史）。 */
    public AlertEvaluationService(
            AlertRuleRepository ruleRepository,
            AlertRepository alertRepository,
            ProbeRepository probeRepository,
            ProbeResultRepository probeResultRepository,
            MetricQueryPort metricQueryPort,
            AlertNotifier notifier) {
        this(
                ruleRepository, alertRepository, probeRepository, probeResultRepository,
                metricQueryPort, notifier, null);
    }

    /** 完整构造（含告警历史事件仓储）。 */
    @Autowired
    public AlertEvaluationService(
            AlertRuleRepository ruleRepository,
            AlertRepository alertRepository,
            ProbeRepository probeRepository,
            ProbeResultRepository probeResultRepository,
            MetricQueryPort metricQueryPort,
            AlertNotifier notifier,
            AlertEventRepository alertEventRepository) {
        this.ruleRepository = ruleRepository;
        this.alertRepository = alertRepository;
        this.probeRepository = probeRepository;
        this.probeResultRepository = probeResultRepository;
        this.metricQueryPort = metricQueryPort;
        this.notifier = notifier;
        this.alertEventRepository = alertEventRepository;
    }

    /**
     * 跑一轮求值（<strong>跨租户</strong>，只扫 M12 自己的规则表）。
     *
     * @param now 本轮时刻
     * @return 发生了状态迁移的次数
     */
    public int evaluateAll(Instant now) {
        int transitioned = 0;
        long cursor = 0L;
        for (int batch = 0; batch < MAX_RULE_BATCHES; batch++) {
            List<AlertRule> rules = ruleRepository.findEnabledBatch(cursor, RULE_BATCH);
            if (rules.isEmpty()) {
                break;
            }
            for (AlertRule rule : rules) {
                if (rule.id() != null) {
                    cursor = Math.max(cursor, rule.id());
                }
                transitioned += evaluateRule(rule, now);
            }
        }
        return transitioned;
    }

    /**
     * 求值一条规则（按来源分派）。
     *
     * @param rule 规则
     * @param now  时刻
     * @return 迁移次数
     */
    private int evaluateRule(AlertRule rule, Instant now) {
        return rule.source() == AlertSource.PROBE
                ? evaluateProbeRule(rule, now)
                : evaluateMetricRule(rule, now);
    }

    /**
     * 求值一条探测规则（对象是它绑定的那个探测项）。
     *
     * @param rule 规则
     * @param now  时刻
     * @return 迁移次数
     */
    private int evaluateProbeRule(AlertRule rule, Instant now) {
        if (rule.probeId() == null) {
            return 0;
        }
        Optional<ProbeResult> latest =
                probeResultRepository.findPage(rule.tenantId(), rule.probeId(), 0, 1).stream()
                        .findFirst();
        // ⚠️ **从未探过** → 判不了（不是「不满足」）。
        ConditionOutcome outcome = latest
                .map(result -> rule.satisfiedByProbe(!result.success())
                        ? ConditionOutcome.SATISFIED
                        : ConditionOutcome.NOT_SATISFIED)
                .orElse(ConditionOutcome.UNKNOWN);
        return apply(rule, Alert.probeSubject(rule.probeId()), outcome, now);
    }

    /**
     * 求值一条指标规则（对**每台有数据的服务器**各一次）。
     *
     * @param rule 规则
     * @param now  时刻
     * @return 迁移次数
     */
    private int evaluateMetricRule(AlertRule rule, Instant now) {
        MetricKind kind = rule.metricKind();
        if (kind == null) {
            return 0;
        }
        List<Long> serverIds = rule.serverId() != null
                ? List.of(rule.serverId())
                : metricQueryPort.serversWithSamples(
                        rule.tenantId(), now.minusSeconds(SERVER_WINDOW_SECONDS), now);
        int transitioned = 0;
        for (long serverId : serverIds) {
            MetricValue value = metricQueryPort
                    .latest(rule.tenantId(), serverId, List.of(kind))
                    .map(sample -> sample.values().getOrDefault(kind, MetricValue.unknown()))
                    .orElseGet(MetricValue::unknown);
            ConditionOutcome outcome =
                    AlertRuleEvaluator.metricOutcome(value, rule.comparator(), rule.threshold());
            transitioned += apply(rule, Alert.serverSubject(serverId), outcome, now);
        }
        return transitioned;
    }

    /**
     * 把一次条件判定应用到「规则 + 对象」上（<strong>推进状态机 + 必要时投递</strong>）。
     *
     * @param rule       规则
     * @param subjectKey 告警对象键
     * @param outcome    条件判定
     * @param now        时刻
     * @return 迁移次数（0 或 1）
     */
    private int apply(AlertRule rule, String subjectKey, ConditionOutcome outcome, Instant now) {
        Alert alert = alertRepository
                .findByRuleAndSubject(rule.tenantId(), rule.id(), subjectKey)
                .orElseGet(() -> alertRepository.insert(
                        new Alert(rule.tenantId(), rule.id(), subjectKey, now)));
        AlertRuleEvaluator.Decision decision = AlertRuleEvaluator.evaluate(
                rule, alert.state(), alert.consecutiveBreaches(), outcome);
        if (decision.nextState() == alert.state()
                && decision.nextConsecutiveBreaches() == alert.consecutiveBreaches()) {
            // ⚠️ **原地不动**（含「值未知」）→ 不写库：
            //    既省一次 UPDATE，也避免把版本号白白推高（那会让用户的编辑冲突）。
            return 0;
        }
        AlertState previousState = alert.state();
        alert.transitionTo(decision.nextState(), decision.nextConsecutiveBreaches(), now);
        Alert saved = alertRepository.updateWithVersion(alert).orElse(null);
        if (saved == null) {
            // ⚠️ 版本冲突 → **跳过本轮**（下一轮会重新求值），不重试。
            return 0;
        }
        if (decision.notifyFired() || decision.notifyResolved()) {
            recordTransitionEvent(rule, saved, previousState, decision, now);
            notify(rule, saved, decision, now);
        }
        return 1;
    }

    private void recordTransitionEvent(
            AlertRule rule, Alert saved, AlertState previousState,
            AlertRuleEvaluator.Decision decision, Instant now) {
        if (alertEventRepository == null || saved.id() == null) {
            return;
        }
        AlertEventType eventType = decision.notifyFired()
                ? AlertEventType.FIRED
                : AlertEventType.RESOLVED;
        String detail = decision.notifyFired()
                ? "规则「" + rule.name() + "」连续触发，告警进入 FIRING"
                : "规则「" + rule.name() + "」恢复正常，告警进入 RESOLVED";
        try {
            alertEventRepository.insert(new AlertEvent(
                    null, saved.tenantId(), saved.id(), saved.ruleId(), saved.subjectKey(),
                    eventType, previousState.name(), saved.state().name(),
                    "system:monitor", detail, now));
        } catch (DataAccessException ex) {
            LOG.warn("记录告警历史事件失败（alertId={}, type={}）：{}", saved.id(), eventType, ex.getMessage());
        }
    }

    /**
     * 投递一条通知（⚠️ 沉默期内跳过，但<strong>状态已经推进过了</strong>）。
     *
     * @param rule     规则
     * @param alert    告警（<strong>已落库</strong>）
     * @param decision 求值结果
     * @param now      时刻
     */
    private void notify(
            AlertRule rule, Alert alert, AlertRuleEvaluator.Decision decision, Instant now) {
        if (alert.isSilenced(now)) {
            // ⚠️ 沉默期内**不通知**，但状态照常推进 —— 否则沉默期结束时会漏掉中间的变化。
            return;
        }
        AlertNotifier.AlertEventKind kind = decision.notifyFired()
                ? AlertNotifier.AlertEventKind.FIRED
                : AlertNotifier.AlertEventKind.RESOLVED;
        AlertNotifier.NotifyOutcome outcome;
        try {
            outcome = notifier.notify(rule, alert, kind, now);
        } catch (NexoraException | DataAccessException ex) {
            // ⚠️ 投递失败**不回滚状态** —— 告警状态是事实，通知是投递。
            // ⚠️ 只捕**可预期的两类**（领域拒绝 / 连接抖动）；未预期的异常**不吞**，
            //    让它冒到调度器（Spring 记 ERROR 并继续调度）—— 吞掉它会让真正的问题
            //    再也不出现（与 M20 `NotificationDispatchJob.guarded()` 同款）。
            LOG.warn("M12 告警投递失败（ruleId={}, kind={}）：{}", rule.id(), kind, ex.getMessage());
            return;
        }
        if (!outcome.delivered()) {
            LOG.warn("M12 告警投递未送达（ruleId={}, kind={}, 原因={}）",
                    rule.id(), kind, outcome.failureReason());
            return;
        }
        // ⚠️ 记「上次成功通知的时刻」—— 它是**防重复通知的持久证据**。
        alert.markNotified(now);
        alertRepository.updateWithVersion(alert);
    }
}
