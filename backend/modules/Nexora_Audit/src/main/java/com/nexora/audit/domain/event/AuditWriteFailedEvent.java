package com.nexora.audit.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 审计写入失败事件。
 *
 * <p>审计落库失败、降级为结构化日志时发布。
 *
 * <p><strong>这个事件的价值在于它不依赖数据库</strong>
 * （{@code 06-event-contract.md} §4.2）：审计写入失败最常见的原因就是数据库不可用
 * （连接耗尽、磁盘满、约束拒绝）。此时若告警链路也要写库，告警和审计会一起消失——
 * 而「审计在丢」这件事恰恰是最需要立刻知道的。
 *
 * <p>因此本事件的消费方<strong>必须能在不写库的前提下处理它</strong>：
 * 记为指标、写日志、发通知。这是本模块唯一要求「订阅方不得写库」的事件。
 * 载荷因此只含标量与字符串，不含任何实体或集合。
 *
 * <p><strong>载荷不含原始 {@code detail}</strong>：写入失败时记录的内容可能
 * 本身就含有触发约束的原因（例如脱敏黑名单命中），把它带进告警链路会把
 * 敏感值扩散到更多系统。
 *
 * @param action        动作标识；无法解析时为原始字符串
 * @param resourceType  资源类型；未知时为 {@code "unknown"}
 * @param tenantId      租户标识，{@code 0} 表示平台级
 * @param failureReason 失败原因（异常类型 + 摘要，不含堆栈与敏感值）
 * @param occurredAt    事件发生时间
 */
public record AuditWriteFailedEvent(
        String action,
        String resourceType,
        long tenantId,
        String failureReason,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 必要字段为空
     */
    public AuditWriteFailedEvent {
        Objects.requireNonNull(action, "动作标识不能为空");
        Objects.requireNonNull(resourceType, "资源类型不能为空");
        Objects.requireNonNull(failureReason, "失败原因不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
