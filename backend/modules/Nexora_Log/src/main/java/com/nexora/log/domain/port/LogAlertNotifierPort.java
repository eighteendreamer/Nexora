package com.nexora.log.domain.port;

import com.nexora.log.domain.model.LogAlert;
import com.nexora.log.domain.model.LogRule;
import java.time.Instant;

/**
 * 告警投递端口（走 M20）—— 由 {@code adapter/output/alert/NotificationAlertNotifier} 实现。
 *
 * <p>⚠️ <strong>投递失败不阻断状态机推进</strong>（{@code 02} §5.3）：
 * 状态是<strong>事实</strong>，通知是<strong>投递</strong> ——
 * 失败用返回值表达（不抛），投递证据（{@code lastNotifiedAt}）在成功后才落。
 */
public interface LogAlertNotifierPort {

    /** 投递的事件类型。 */
    enum EventKind {

        /** 刚进入 {@code FIRING}（含重触发与冷却重发）。 */
        FIRED,

        /** 刚进入 {@code RESOLVED}（带持续时长）。 */
        RESOLVED
    }

    /**
     * 投递一条告警通知。
     *
     * @param rule 规则
     * @param alert 告警（**已推进到新状态**——先状态后投递）
     * @param kind 事件类型（决定事件码：{@code log.alert.fired} / {@code log.alert.resolved}）
     * @param now 当前时刻
     * @return 结果（失败原因不含供应商响应体，也不含收件人地址）
     */
    NotifyOutcome notify(LogRule rule, LogAlert alert, EventKind kind, Instant now);

    /**
     * 投递结果。
     *
     * @param delivered   {@code true} = 至少投出了一个收件人
     * @param failureKind 失败分类（{@code NO_WORKFLOW} 等；成功时为 {@code null}）
     */
    record NotifyOutcome(boolean delivered, String failureKind) {

        /**
         * 成功。
         *
         * @return 结果
         */
        public static NotifyOutcome ok() {
            return new NotifyOutcome(true, null);
        }

        /**
         * 失败。
         *
         * @param failureKind 失败分类
         * @return 结果
         */
        public static NotifyOutcome failed(String failureKind) {
            return new NotifyOutcome(false, failureKind);
        }
    }
}
