package com.nexora.monitor.domain.port;

import com.nexora.monitor.domain.model.Alert;
import com.nexora.monitor.domain.model.AlertRule;
import java.time.Instant;

/**
 * 告警投递端口（{@code 01-module-design.md} D108）。
 *
 * <h2>⚠️ 本模块<u>不</u>自己发邮件 / webhook</h2>
 * <p>{@code 00-scope} D8：投递走 M20（模板渲染、渠道、重试、投递日志、用户偏好）。
 * 本端口把「通知模块」关在接口后面 —— 换投递实现<strong>不动</strong>领域层。
 *
 * <h2>⚠️ 失败用返回值表达</h2>
 * <p>与 {@link ProbeTransport} 同一条判据（{@code MEMORY.md} 4.17）。
 * ⚠️ 且<strong>投递失败不阻断状态机推进</strong>：告警状态是<strong>事实</strong>，
 * 通知是<strong>投递</strong>（{@code 01} D110 的降级矩阵）——
 * 「通知发不出去」不该让「告警没发生过」。
 */
public interface AlertNotifier {

    /**
     * 要投递的是哪一类事件。
     *
     * <p>⚠️ <strong>两类都要发</strong> —— 恢复通知是运维<strong>最需要</strong>的一条
     * （它回答「问题结束了没有」）。
     */
    enum AlertEventKind {

        /** 刚触发（{@code PENDING → FIRING}）。 */
        FIRED,

        /** 刚恢复（{@code FIRING → RESOLVED}）。 */
        RESOLVED
    }

    /**
     * 一次投递的结果。
     *
     * @param delivered     是否投递成功
     * @param failureReason 失败原因（成功时为 {@code null}）；⚠️ <strong>不含供应商响应体</strong>
     */
    record NotifyOutcome(boolean delivered, String failureReason) {
    }

    /**
     * 投递一条告警通知。
     *
     * <p>⚠️ <strong>载荷必须带足以让收件人<u>不误判</u>的字段</strong>
     * （{@code MEMORY.md} 4.13）：规则名 / 级别 / 对象 / <strong>触发时刻</strong>
     * （恢复通知要算持续时间）/ 连续不满足次数。
     * 实现在 {@code adapter/output/alert} 里把这些填进 M20 的模板变量。
     *
     * @param rule 规则（提供级别与渠道）
     * @param alert 告警（提供对象、状态与时间线）
     * @param kind  事件类型
     * @param now   投递时刻
     * @return 投递结果
     */
    NotifyOutcome notify(AlertRule rule, Alert alert, AlertEventKind kind, Instant now);
}
