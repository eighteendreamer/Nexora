package com.nexora.server.domain.repository;

import java.time.Instant;
import java.util.List;

/**
 * 命令执行日志仓储（<strong>只追加 + 滚动保留 90 天</strong>）。
 *
 * <p>⚠️ <strong>本仓储不提供 {@code update} / {@code deleteById}</strong> ——
 * 命令日志是<strong>审计性记录</strong>，改它等于<strong>篡改审计</strong>。
 *
 * <p>⚠️ <strong>不存命令全文</strong>（{@code 03-database-design.md} §3.7）：
 * 只存 {@code commandSha256}（可比对）+ {@code commandDigest}（可读）。
 */
public interface ServerCommandLogRepository {

    /**
     * 追加一条命令日志。
     *
     * @param log 日志
     * @return 落库后的日志（<strong>含生成的主键</strong> —— 事件载荷需要它做幂等键）
     */
    CommandLogView append(CommandLogView log);

    /**
     * 查某服务器的命令历史（按时间倒序）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @param offset   跳过多少条
     * @param limit    最多返回多少条
     * @return 日志列表
     */
    List<CommandLogView> findByServerId(long tenantId, long serverId, int offset, int limit);

    /**
     * 统计某服务器的命令数。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 总数
     */
    long countByServerId(long tenantId, long serverId);

    /**
     * 删除早于某时刻的日志（滚动清理）。
     *
     * @param before 时间界限
     * @return 删除行数
     */
    int deleteOlderThan(Instant before);

    /**
     * 命令日志读模型。
     *
     * <p>⚠️ {@code denied = true} 时 {@code exitCode} 必须为 {@code null}
     * 且 {@code deniedRule} 非空 —— 库层的 {@code ck_command_log_denied_shape}
     * 与它同源。
     *
     * @param id            标识（追加时为 {@code null}）
     * @param tenantId      租户标识
     * @param serverId      服务器标识
     * @param commandSha256 命令的 SHA-256
     * @param commandDigest 脱敏摘要
     * @param exitCode      退出码，被拒绝时为 {@code null}
     * @param durationMs    耗时（毫秒），被拒绝时为 {@code null}
     * @param outputBytes   输出字节数，被拒绝时为 {@code null}
     * @param truncated     输出是否被截断
     * @param denied        是否被拒绝
     * @param deniedRule    命中的规则 id，未被拒绝时为 {@code null}
     * @param executedBy    执行人
     * @param executedAt    执行时间
     */
    record CommandLogView(
            Long id,
            long tenantId,
            long serverId,
            String commandSha256,
            String commandDigest,
            Integer exitCode,
            Integer durationMs,
            Integer outputBytes,
            boolean truncated,
            boolean denied,
            String deniedRule,
            String executedBy,
            Instant executedAt) {
    }
}
