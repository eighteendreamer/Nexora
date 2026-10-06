package com.nexora.server.adapter.input.web.dto;

import com.nexora.server.domain.repository.ServerCommandLogRepository;
import java.time.Instant;

/**
 * 命令日志响应（{@code 04-api-contract.md} §2.6）。
 *
 * <h2>⚠️ <u>不含</u>命令全文</h2>
 * <p>只有 {@code commandSha256}（可比对）与 {@code commandDigest}（可读）。
 * <p>理由：§57 禁止凭据进日志，而命令里可能含 {@code -p密码}
 * （{@code 03-database-design.md} §3.7）。
 *
 * @param id            标识
 * @param commandSha256 命令的 SHA-256
 * @param commandDigest 脱敏摘要
 * @param exitCode      退出码，被拒绝时为 {@code null}
 * @param durationMs    耗时，被拒绝时为 {@code null}
 * @param outputBytes   输出字节数，被拒绝时为 {@code null}
 * @param truncated     是否被截断
 * @param denied        是否被拒绝
 * @param deniedRule    命中的规则 id，未被拒绝时为 {@code null}
 * @param executedBy    执行人
 * @param executedAt    执行时间
 */
public record ServerCommandLogResponse(
        long id,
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

    /**
     * 从读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static ServerCommandLogResponse from(
            ServerCommandLogRepository.CommandLogView view) {
        return new ServerCommandLogResponse(
                view.id() == null ? 0L : view.id(),
                view.commandSha256(), view.commandDigest(),
                view.exitCode(), view.durationMs(), view.outputBytes(),
                view.truncated(), view.denied(), view.deniedRule(),
                view.executedBy(), view.executedAt());
    }
}
