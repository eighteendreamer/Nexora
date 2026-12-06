package com.nexora.monitor.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import com.nexora.monitor.domain.MonitorErrorCode;
import com.nexora.monitor.domain.model.Alert;
import com.nexora.monitor.domain.model.AlertEvent;
import com.nexora.monitor.domain.model.AlertEventType;
import com.nexora.monitor.domain.repository.AlertEventRepository;
import com.nexora.monitor.domain.repository.AlertRepository;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 告警命令服务（{@code 04-api-contract} §2.4 端点 11 / 12）。
 *
 * <h2>⚠️⚠️ 「静默」与「确认」<u>刻意分开</u>，合成一个会让漏掉告警</h2>
 * <table border="1">
 *   <caption>两个动作的语义差别</caption>
 *   <tr><th>动作</th><th>语义</th><th>改变通知行为？</th></tr>
 *   <tr><td>{@link #silence}</td>
 *       <td>一段时间内<strong>不再通知</strong>（{@code silencedUntil = now + minutes}）</td>
 *       <td>✅ <strong>改变</strong></td></tr>
 *   <tr><td>{@link #acknowledge}</td>
 *       <td>「我看到了」（记 {@code acknowledgedAt} / {@code acknowledgedBy}）</td>
 *       <td>❌ <strong>不改变</strong> —— 沉默期外仍会通知</td></tr>
 * </table>
 * ⚠️ 合成一个「已处理」会让「<strong>我看到了但还没修</strong>」
 * <strong>静默地停止后续通知</strong> —— 而那正是<strong>漏掉告警</strong>的常见原因
 * （{@code 04} §3.4）。
 *
 * <h2>⚠️ 两者都<u>不</u>推进状态机</h2>
 * <p>状态由 {@code AlertEvaluationService} 按「条件是否满足」推进 ——
 * 「我看到了」不是「问题解决了」。⚠️ 若确认顺手把状态改成 {@code RESOLVED}，
 * 会<strong>发出一条假的恢复通知</strong>。
 */
@Service
public class AlertCommandService {

    private final AlertRepository alertRepository;
    private final MonitorWriteSupport writeSupport;
    private final CurrentOperatorResolver operatorResolver;
    private final AlertEventRepository alertEventRepository;

    /** 兼容旧三参构造。 */
    public AlertCommandService(
            AlertRepository alertRepository,
            MonitorWriteSupport writeSupport,
            CurrentOperatorResolver operatorResolver) {
        this(alertRepository, writeSupport, operatorResolver, null);
    }

    /** 完整构造（含告警历史事件仓储）。 */
    @Autowired
    public AlertCommandService(
            AlertRepository alertRepository,
            MonitorWriteSupport writeSupport,
            CurrentOperatorResolver operatorResolver,
            AlertEventRepository alertEventRepository) {
        this.alertRepository = alertRepository;
        this.writeSupport = writeSupport;
        this.operatorResolver = operatorResolver;
        this.alertEventRepository = alertEventRepository;
    }

    /**
     * 静默一段时间（端点 11）。
     *
     * @param id      告警标识
     * @param minutes 静默分钟数（0–10080）
     * @return 更新后的告警
     * @throws NexoraException 不存在（404）／分钟数越界（409 由聚合给出）／版本冲突（409）
     */
    public Alert silence(long id, int minutes) {
        Alert alert = requireAlert(id);
        Instant now = Instant.now();
        String operator = operatorResolver.resolve();
        alert.silence(minutes, now);
        Alert saved = persist(alert, "silence minutes=" + minutes);
        recordActionEvent(saved, AlertEventType.SILENCED, operator, "静默 " + minutes + " 分钟", now);
        return saved;
    }

    /**
     * 确认「我看到了」（端点 12）。
     *
     * <p>⚠️ 它<strong>不</strong>改变通知行为 —— 沉默期外仍会通知。
     *
     * @param id 告警标识
     * @return 更新后的告警
     * @throws NexoraException 不存在（404）／版本冲突（409）
     */
    public Alert acknowledge(long id) {
        Alert alert = requireAlert(id);
        Instant now = Instant.now();
        String operator = operatorResolver.resolve();
        alert.acknowledge(operator, now);
        Alert saved = persist(alert, "acknowledge");
        recordActionEvent(saved, AlertEventType.ACKNOWLEDGED, operator, "已确认知悉该告警", now);
        return saved;
    }

    private void recordActionEvent(
            Alert saved, AlertEventType eventType, String operator, String detail, Instant now) {
        if (alertEventRepository == null || saved.id() == null) {
            return;
        }
        alertEventRepository.insert(new AlertEvent(
                null, saved.tenantId(), saved.id(), saved.ruleId(), saved.subjectKey(),
                eventType, saved.state().name(), saved.state().name(), operator, detail, now));
    }

    /**
     * 取告警（<strong>带租户</strong>）。
     *
     * @param id 告警标识
     * @return 告警
     * @throws NexoraException 不存在或不属于本租户（404）
     */
    private Alert requireAlert(long id) {
        long tenantId = TenantContext.requireId();
        return alertRepository
                .findById(tenantId, id)
                .orElseThrow(() -> new NexoraException(
                        MonitorErrorCode.MONITOR_ALERT_NOT_FOUND, "告警不存在：" + id));
    }

    /**
     * 落库并记审计。
     *
     * @param alert  告警
     * @param detail 审计细节
     * @return 更新后的告警
     * @throws NexoraException 版本冲突（409）
     */
    private Alert persist(Alert alert, String detail) {
        Alert saved = alertRepository
                .updateWithVersion(alert)
                .orElseThrow(() -> new NexoraException(
                        MonitorErrorCode.MONITOR_VERSION_CONFLICT, "告警已被他人修改，请刷新后重试"));
        writeSupport.audit(
                saved.id(), MonitorWriteSupport.ACTION_ALERT_HANDLE, false, detail);
        return saved;
    }
}
