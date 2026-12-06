package com.nexora.monitor.adapter.output.alert;

import com.nexora.monitor.domain.model.Alert;
import com.nexora.monitor.domain.model.AlertRule;
import com.nexora.monitor.domain.port.AlertNotifier;
import com.nexora.notification.api.EventSendResult;
import com.nexora.notification.api.NotificationFacade;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 告警投递适配器：把 {@link AlertNotifier} 接到 M20 的 {@code api} 上。
 *
 * <h2>⚠️⚠️ 它用 {@code sendByEvent}，<u>不</u>用 {@code send}</h2>
 * <p>{@code send(...)} 要求调用方<strong>指定收件人</strong>（{@code recipientUserId} 必填）——
 * 而「告警发给谁」是<strong>运维在 M20 的工作流里配的</strong>
 * （M12 的 {@code 00-scope} §9.4：用户 2026-10-12 拍板「让 M20 的工作流支持收件人」）。
 * ⚠️ 本模块<strong>只知道事件码</strong>，<strong>不知道也不该知道</strong>收件人是谁。
 *
 * <h2>⚠️⚠️ 两个事件码是本模块与 M20 的<u>契约</u>，不是可随意改的字符串</h2>
 * <p>{@link #EVENT_ALERT_FIRED} / {@link #EVENT_ALERT_RESOLVED} ——
 * ⚠️ 运维必须在 M20 里为<strong>这两个码</strong>配工作流（模板 + 渠道 + 收件人），
 * 否则投递会返回 {@code NO_WORKFLOW}。
 * ⚠️ 这也正是 {@code 01-module-design} D108 说的「<strong>必须在启用规则前确保配置存在</strong>」——
 * 而现在它有了<strong>可观察的失败信号</strong>（不再是「影响 0 行、不报错」）。
 *
 * <h2>⚠️ 载荷带足以让收件人<u>不误判</u>的字段</h2>
 * <p>尤其 <strong>{@code startedAt} 与 {@code durationMinutes}</strong> ——
 * 恢复通知里「故障持续了多久」正是运维最需要的那一条
 * （{@code 02} §5.3；{@code MEMORY.md} 4.13：载荷要带足以让订阅方不误判的字段）。
 *
 * <h2>⚠️ 失败用返回值表达（{@code MEMORY.md} 4.17）</h2>
 * <p>且<strong>投递失败不阻断状态机推进</strong>：告警状态是<strong>事实</strong>，
 * 通知是<strong>投递</strong>（{@code 01} D110 的降级矩阵）。
 */
@Component("monitorAlertNotifierAdapter")
public class NotificationAlertNotifier implements AlertNotifier {

    /** ⚠️ 本模块与 M20 的**契约事件码**：告警刚触发。 */
    public static final String EVENT_ALERT_FIRED = "monitor.alert.fired";

    /** ⚠️ 本模块与 M20 的**契约事件码**：告警刚恢复。 */
    public static final String EVENT_ALERT_RESOLVED = "monitor.alert.resolved";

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
    public NotifyOutcome notify(AlertRule rule, Alert alert, AlertEventKind kind, Instant now) {
        String eventCode =
                kind == AlertEventKind.FIRED ? EVENT_ALERT_FIRED : EVENT_ALERT_RESOLVED;
        EventSendResult result =
                notificationFacade.sendByEvent(
                        rule.tenantId(),
                        eventCode,
                        variablesOf(rule, alert, kind),
                        rule.channels());
        if (result.deliveredSomething()) {
            return new NotifyOutcome(true, null);
        }
        // ⚠️ 失败原因用 M20 的**状态名**（不是异常消息）——
        //    它不含供应商响应体，也不含收件人地址。
        return new NotifyOutcome(false, result.status().name());
    }

    /**
     * 组装模板变量。
     *
     * <p>⚠️ <strong>字段名是模板作者要用的名字</strong> —— 改它等于改模板，
     * 因此它们是<strong>本类的契约</strong>（与事件码同级）。
     *
     * @param rule 规则
     * @param alert 告警
     * @param kind 事件类型
     * @return 变量（<strong>已按插入顺序</strong>，便于日志与排查）
     */
    private static Map<String, String> variablesOf(
            AlertRule rule, Alert alert, AlertEventKind kind) {
        Map<String, String> variables = new LinkedHashMap<>();
        variables.put("ruleName", rule.name());
        variables.put("severity", rule.severity().name());
        variables.put("subject", alert.subjectKey());
        variables.put("state", alert.state().name());
        variables.put("eventKind", kind.name());
        variables.put("consecutiveBreaches", String.valueOf(alert.consecutiveBreaches()));
        variables.put("firstBreachAt", String.valueOf(alert.firstBreachAt()));
        variables.put("startedAt", String.valueOf(alert.startedAt()));
        // ⚠️ 恢复通知里**最有用**的一个字段：故障持续了多久。
        //    没有它，收件人只看到「恢复了」，无法判断「要不要复盘」。
        variables.put("durationMinutes", durationMinutes(alert, kind));
        return variables;
    }

    /**
     * 故障持续时长（分钟，字符串形式）。
     *
     * <p>⚠️ 只有 {@code RESOLVED} 且 {@code startedAt} 存在时才有意义 ——
     * 其余情况返回空串（模板里会渲染成空，而不是一个**假的 0**）。
     *
     * @param alert 告警
     * @param kind  事件类型
     * @return 分钟数（字符串），不适用时为空串
     */
    private static String durationMinutes(Alert alert, AlertEventKind kind) {
        if (kind != AlertEventKind.RESOLVED
                || alert.startedAt() == null
                || alert.resolvedAt() == null) {
            // ⚠️ 空串而不是 "0" —— 「不知道持续了多久」与「持续了 0 分钟」是两件事
            //    （「未知 ≠ 否」在本模块的第 N 个落点）。
            return "";
        }
        return String.valueOf(
                Duration.between(alert.startedAt(), alert.resolvedAt()).toMinutes());
    }
}
