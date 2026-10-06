package com.nexora.server.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 危险命令被拦截事件（<strong>安全事件</strong>）。
 *
 * <p>预期订阅方：M20 Notification（安全告警）。
 * <strong>当前无订阅方</strong>。
 *
 * <h2>⚠️ 与 {@link ServerCommandExecutedEvent} <u>互斥</u></h2>
 * <p>一次命令执行要么成功、要么被拦 —— <strong>不会两者都发</strong>
 * （{@code 06-event-contract.md} §6）。
 * 这与库层的 {@code ck_command_log_denied_shape}
 * （「被拒绝」与「有退出码」互斥）是<strong>同一件事的两个层面</strong>。
 *
 * <p>⚠️ 载荷同样<strong>不含命令全文</strong>（§3.2 禁令 1）。
 *
 * @param tenantId      租户标识
 * @param serverId      服务器标识
 * @param commandSha256 命令的 SHA-256
 * @param commandDigest 脱敏摘要
 * @param ruleId        命中的规则 id
 * @param mode          规则模式（{@code DENY} / {@code CONFIRM}）
 * @param executedBy    执行人
 * @param occurredAt    发生时间
 */
public record ServerCommandDeniedEvent(
        long tenantId,
        long serverId,
        String commandSha256,
        String commandDigest,
        String ruleId,
        String mode,
        String executedBy,
        Instant occurredAt) {

    /**
     * 紧凑构造器：只做非空断言。
     *
     * @param tenantId      租户标识
     * @param serverId      服务器标识
     * @param commandSha256 命令哈希
     * @param commandDigest 摘要
     * @param ruleId        规则 id
     * @param mode          模式
     * @param executedBy    执行人
     * @param occurredAt    发生时间
     */
    public ServerCommandDeniedEvent {
        Objects.requireNonNull(commandSha256, "commandSha256");
        Objects.requireNonNull(commandDigest, "commandDigest");
        Objects.requireNonNull(ruleId, "ruleId");
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(executedBy, "executedBy");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }

    /**
     * 构造。
     *
     * @param tenantId      租户标识
     * @param serverId      服务器标识
     * @param commandSha256 命令哈希
     * @param commandDigest 摘要
     * @param ruleId        规则 id
     * @param mode          模式
     * @param executedBy    执行人
     * @return 事件
     */
    public static ServerCommandDeniedEvent of(
            long tenantId, long serverId, String commandSha256, String commandDigest,
            String ruleId, String mode, String executedBy) {
        return new ServerCommandDeniedEvent(
                tenantId, serverId, commandSha256, commandDigest,
                ruleId, mode, executedBy, Instant.now());
    }
}
