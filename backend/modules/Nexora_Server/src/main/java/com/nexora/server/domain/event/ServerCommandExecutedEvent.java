package com.nexora.server.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 命令执行完成事件。
 *
 * <p>预期订阅方：M13 Log。 <strong>当前无订阅方</strong>。
 *
 * <h2>⚠️ 载荷<u>不含命令全文</u>（{@code 06-event-contract.md} §3.2 禁令 1）</h2>
 * <p>§57 明列「Secrets 不允许写审计明文」，
 * 而<strong>命令里可能含密码</strong>（{@code mysql -pXXX}）。
 * <p>因此只带两个字段：
 * <ul>
 *   <li>{@code commandSha256} —— <strong>可比对</strong>（同一命令两次执行哈希相同）；</li>
 *   <li>{@code commandDigest} —— <strong>可读</strong>（前 32 字符 + 疑似凭据打码）。</li>
 * </ul>
 * <p>为什么要两个而不是二选一：只给摘要 → 无法精确比对；
 * 只给哈希 → 审计员看不懂那是什么命令。
 *
 * @param tenantId      租户标识
 * @param serverId      服务器标识
 * @param commandLogId  命令日志标识（幂等键）
 * @param commandSha256 命令的 SHA-256
 * @param commandDigest 脱敏摘要
 * @param exitCode      退出码
 * @param durationMs    耗时（毫秒）
 * @param outputBytes   输出字节数
 * @param truncated     输出是否被截断
 * @param executedBy    执行人
 * @param occurredAt    发生时间
 */
public record ServerCommandExecutedEvent(
        long tenantId,
        long serverId,
        long commandLogId,
        String commandSha256,
        String commandDigest,
        int exitCode,
        int durationMs,
        int outputBytes,
        boolean truncated,
        String executedBy,
        Instant occurredAt) {

    /**
     * 紧凑构造器：只做非空断言。
     *
     * @param tenantId      租户标识
     * @param serverId      服务器标识
     * @param commandLogId  命令日志标识
     * @param commandSha256 命令哈希
     * @param commandDigest 摘要
     * @param exitCode      退出码
     * @param durationMs    耗时
     * @param outputBytes   输出字节数
     * @param truncated     是否截断
     * @param executedBy    执行人
     * @param occurredAt    发生时间
     */
    public ServerCommandExecutedEvent {
        Objects.requireNonNull(commandSha256, "commandSha256");
        Objects.requireNonNull(commandDigest, "commandDigest");
        Objects.requireNonNull(executedBy, "executedBy");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }

    /**
     * 构造。
     *
     * @param tenantId      租户标识
     * @param serverId      服务器标识
     * @param commandLogId  命令日志标识
     * @param commandSha256 命令哈希
     * @param commandDigest 摘要
     * @param exitCode      退出码
     * @param durationMs    耗时
     * @param outputBytes   输出字节数
     * @param truncated     是否截断
     * @param executedBy    执行人
     * @return 事件
     */
    public static ServerCommandExecutedEvent of(
            long tenantId, long serverId, long commandLogId, String commandSha256,
            String commandDigest, int exitCode, int durationMs, int outputBytes,
            boolean truncated, String executedBy) {
        return new ServerCommandExecutedEvent(
                tenantId, serverId, commandLogId, commandSha256, commandDigest,
                exitCode, durationMs, outputBytes, truncated, executedBy, Instant.now());
    }
}
