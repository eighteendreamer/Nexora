package com.nexora.iam.domain.event;

import java.time.Instant;

/**
 * 登录失败事件。
 *
 * <p>载荷用 {@code username} 而非 {@code userId}：失败时可能根本没有对应账号
 * （用户名不存在），用 userId 会丢失「有人试图猜账号」这一信息
 * （{@code 06-event-contract.md} §2.2）。订阅方：M05 Audit（登录失败告警）。
 *
 * <p>{@code reason} 只写策略层面的原因（如「密码错误」「账号不存在」
 * 「账号已锁定」），<strong>不含密码本身</strong>。
 *
 * @param tenantId   租户标识
 * @param username   尝试登录的登录名
 * @param reason     失败原因
 * @param occurredAt 发生时间
 */
public record UserLoginFailedEvent(
        long tenantId, String username, String reason, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param username 尝试登录的登录名
     * @param reason   失败原因
     * @return 登录失败事件
     */
    public static UserLoginFailedEvent of(long tenantId, String username, String reason) {
        return new UserLoginFailedEvent(tenantId, username, reason, Instant.now());
    }
}
