package com.nexora.log.adapter.output.alert;

import com.nexora.log.domain.model.LogAlert;
import com.nexora.log.domain.model.LogRule;
import com.nexora.log.domain.port.LogAlertNotifierPort;
import com.nexora.notification.api.EventSendResult;
import com.nexora.notification.api.NotificationFacade;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 告警投递适配器：把 {@link LogAlertNotifierPort} 接到 M20 的 {@code api} 上
 * （照 M12 已打通的形状 —— {@code 02} §5.4）。
 *
 * <h2>⚠️⚠️ 用 {@code sendByEvent}，<u>不</u>用 {@code send}</h2>
 * <p>「日志告警发给谁」是<strong>运维在 M20 的工作流里配的</strong> ——
 * 本模块只知道<strong>事件码</strong>，不知道也不该知道收件人。
 *
 * <h2>⚠️⚠️ 两个事件码是与 M20 的<u>契约</u>（运维按它们配工作流）</h2>
 * <ul>
 *   <li>{@code log.alert.fired} —— 进入 {@code FIRING}（含重触发与冷却重发）；</li>
 *   <li>{@code log.alert.resolved} —— 进入 {@code RESOLVED}。</li>
 * </ul>
 * <p>⚠️ 没配工作流 → 返回 {@code NO_WORKFLOW}（**是返回不是异常**）——
 * 调用方记 WARN（可观察的失败信号，{@code 06} §3.1）。
 *
 * <h2>⚠️ 载荷要带足以让收件人<u>不误判</u>的字段</h2>
 * <p>尤其 {@code durationMinutes}：发 {@code RESOLVED} 时<strong>必须</strong>带持续时长 ——
 * 否则收到「恢复了」的人<strong>不知道它响了多久</strong>；不适用时给<strong>空串</strong>
 * 而不是 {@code "0"}（「不知道」与「0 分钟」是两件事 —— {@code 06} §3.2）。
 */
@Component("logAlertNotifierAdapter")
public class NotificationAlertNotifier implements LogAlertNotifierPort {

    /** ⚠️ 与 M20 的**契约事件码**：告警刚触发。 */
    public static final String EVENT_ALERT_FIRED = "log.alert.fired";

    /** ⚠️ 与 M20 的**契约事件码**：告警刚恢复。 */
    public static final String EVENT_ALERT_RESOLVED = "log.alert.resolved";

    private final NotificationFacade notificationFacade;

    /**
     * 构造。
     *
     * @param notificationFacade M20 的通知门面
     */
    public NotificationAlertNotifier(NotificationFacade notificationFacade) {
        this.notificationFacade = notificationFacade;
    }

    @Override
    public NotifyOutcome notify(LogRule rule, LogAlert alert, EventKind kind, Instant now) {
        String eventCode = kind == EventKind.FIRED ? EVENT_ALERT_FIRED : EVENT_ALERT_RESOLVED;
        EventSendResult result = notificationFacade.sendByEvent(
                rule.tenantId(),
                eventCode,
                variablesOf(rule, alert, kind),
                rule.channels());
        if (result.deliveredSomething()) {
            return NotifyOutcome.ok();
        }
        // ⚠️ 失败原因用 M20 的**状态名**（不含供应商响应体，也不含收件人地址）。
        return NotifyOutcome.failed(result.status().name());
    }

    /**
     * 组装模板变量（**字段名是模板作者要用的名字** —— 改它等于改模板）。
     *
     * @param rule 规则
     * @param alert 告警
     * @param kind 事件类型
     * @return 变量（按插入顺序）
     */
    private static Map<String, String> variablesOf(LogRule rule, LogAlert alert, EventKind kind) {
        Map<String, String> variables = new LinkedHashMap<>();
        variables.put("ruleName", rule.name());
        variables.put("sourceId", String.valueOf(rule.sourceId()));
        variables.put("severity", rule.severity().name());
        variables.put("conditionKind", rule.conditionKind().name());
        variables.put("windowSeconds", String.valueOf(rule.windowSeconds()));
        variables.put("threshold", String.valueOf(rule.threshold()));
        variables.put("hitCount", String.valueOf(alert.hitCount()));
        variables.put("firedAt", alert.firedAt() == null ? "" : alert.firedAt().toString());
        variables.put("resolvedAt", alert.resolvedAt() == null ? "" : alert.resolvedAt().toString());
        // ⚠️ 恢复通知里**最有用**的字段：响了多久。
        //    不适用时**空串**（不是 "0"）—— 「不知道」与「0 分钟」是两件事。
        variables.put("durationMinutes", durationMinutes(alert, kind));
        return variables;
    }

    /**
     * 持续时长（分钟，字符串）。
     *
     * @param alert 告警
     * @param kind  事件类型
     * @return 分钟数；不适用时为空串
     */
    private static String durationMinutes(LogAlert alert, EventKind kind) {
        if (kind != EventKind.RESOLVED || alert.firedAt() == null || alert.resolvedAt() == null) {
            return "";
        }
        return String.valueOf(alert.durationMinutes(alert.resolvedAt()));
    }
}
