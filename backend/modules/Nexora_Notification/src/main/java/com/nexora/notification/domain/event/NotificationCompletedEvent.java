package com.nexora.notification.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 通知已完成事件（{@code 06-event-contract.md} §3.2）。
 *
 * <p>触发时机：<strong>所有投递都到达终态</strong>的那一刻 ——
 * ⚠️ 且<strong>只在「从非终态变为终态」的那一次</strong>发（{@code 06} §6.2）。
 *
 * <p>预期订阅方：<strong>无</strong>（同 {@link NotificationCreatedEvent}）。
 *
 * <h2>⚠️ 为什么用<u>一个</u> {@code outcome} 字段而不是三个事件</h2>
 * <p>三个事件会让「一次通知走完」在订阅方那里变成<strong>三个互斥分支</strong>，
 * 而它们本该是<strong>同一个处理入口</strong>（{@code 06} §3.2）。
 *
 * <h2>⚠️ {@code outcome} 是裸 {@code String}，<u>不是</u> {@code NotificationStatus}</h2>
 * <p>取值只有三个：{@code DELIVERED} / {@code PARTIAL} / {@code FAILED}。
 * ⚠️ 用枚举会让订阅方被迫依赖本模块的 {@code domain.model} 包 ——
 * 而那个包<strong>不是</strong>对外接口（只有 {@code api} 与 {@code domain.event} 是）。
 *
 * <h2>⚠️ {@code suppressedCount} <u>必须</u>在载荷里</h2>
 * <p>否则订阅方看到「{@code DELIVERED} 但 {@code deliveredCount = 0}」
 * 会以为出了故障 —— 而真相是「<strong>用户自己关掉了所有渠道</strong>」（{@code 02} §3.4）。
 *
 * <h2>⚠️ 计数是「那一刻」的快照</h2>
 * <p>若之后又新增了投递行（例如人工重发），<strong>不会</strong>再发一个本事件 ——
 * 那是一次新的投递，订阅方要跟就跟 {@code notificationId} 查最新的投递行（{@code 06} §7.3）。
 *
 * @param tenantId        租户标识
 * @param notificationId  通知标识
 * @param outcome         {@code DELIVERED} / {@code PARTIAL} / {@code FAILED}
 * @param deliveredCount  成功的投递数
 * @param failedCount     终态失败的投递数
 * @param suppressedCount 被用户偏好拦掉的渠道数
 * @param completedAt     完成时刻
 */
public record NotificationCompletedEvent(
        long tenantId,
        long notificationId,
        String outcome,
        int deliveredCount,
        int failedCount,
        int suppressedCount,
        Instant completedAt) {

    /** 三种结果（{@code 02} §3.1 的三个终态）。 */
    public static final String OUTCOME_DELIVERED = "DELIVERED";

    /** 部分成功。 */
    public static final String OUTCOME_PARTIAL = "PARTIAL";

    /** 全部失败。 */
    public static final String OUTCOME_FAILED = "FAILED";

    /**
     * 紧凑构造器：只做非空与范围断言。
     *
     * @param tenantId        租户标识
     * @param notificationId  通知标识
     * @param outcome         结果
     * @param deliveredCount  成功数
     * @param failedCount     失败数
     * @param suppressedCount 被拦数
     * @param completedAt     完成时刻
     */
    public NotificationCompletedEvent {
        Objects.requireNonNull(outcome, "结果不可为空");
        Objects.requireNonNull(completedAt, "完成时刻不可为空");
        if (!OUTCOME_DELIVERED.equals(outcome)
                && !OUTCOME_PARTIAL.equals(outcome)
                && !OUTCOME_FAILED.equals(outcome)) {
            // ⚠️ 载荷只允许三个终态 —— 传 PENDING/DELIVERING 说明调用方算错了
            throw new IllegalArgumentException("结果必须是三个终态之一，实际：" + outcome);
        }
        if (deliveredCount < 0 || failedCount < 0 || suppressedCount < 0) {
            throw new IllegalArgumentException("计数不可为负");
        }
    }

    /**
     * 构造事件。
     *
     * @param tenantId        租户标识
     * @param notificationId  通知标识
     * @param outcome         结果
     * @param deliveredCount  成功数
     * @param failedCount     失败数
     * @param suppressedCount 被拦数
     * @param completedAt     完成时刻
     * @return 事件
     */
    public static NotificationCompletedEvent of(
            long tenantId, long notificationId, String outcome, int deliveredCount, int failedCount,
            int suppressedCount, Instant completedAt) {
        return new NotificationCompletedEvent(
                tenantId, notificationId, outcome, deliveredCount, failedCount, suppressedCount,
                completedAt);
    }
}
