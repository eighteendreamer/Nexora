package com.nexora.server.application;

/**
 * 一次命令执行的结果（{@code 04-api-contract.md} §2.6）。
 *
 * <h2>⚠️⚠️ {@code stdout} / {@code stderr} <u>不做脱敏</u>，这与「审计只存摘要」不矛盾</h2>
 * <p>两个位置处理不同，因为它们面对的风险不同：
 * <table border="1">
 *   <caption>同一份输出在两处的处理</caption>
 *   <tr><th>位置</th><th>处理</th><th>理由</th></tr>
 *   <tr><td>审计 / 命令日志</td><td>只存 SHA-256 + 脱敏摘要</td><td>防「事后泄漏」——命令里可能含 {@code -p密码}</td></tr>
 *   <tr><td><strong>本次响应</strong></td><td><strong>原样返回</strong></td><td>用户<strong>刚刚输入</strong>了它，对它不是秘密；脱敏会让「看输出」这个功能失效</td></tr>
 * </table>
 *
 * <p><strong>判据：「日志里不留」与「不还给本人」是两件事。</strong>
 *
 * @param commandLogId 命令日志标识（前端可用它去查历史）
 * @param exitCode     退出码；被拒绝时为 {@code null}
 * @param stdout       标准输出（原样，**不脱敏**）
 * @param stderr       标准错误（原样，**不脱敏**）
 * @param durationMs   耗时（毫秒）；被拒绝时为 {@code 0}
 * @param outputBytes  输出字节数
 * @param truncated    输出是否被截断（超过 {@code maxOutputBytes}）
 * @param denied       是否被危险命令策略拒绝
 */
public record CommandExecutionView(
        Long commandLogId,
        Integer exitCode,
        String stdout,
        String stderr,
        long durationMs,
        int outputBytes,
        boolean truncated,
        boolean denied) {

    /**
     * 构造一个「被拒绝」的结果（{@code exitCode} 为 {@code null}）。
     *
     * <p>⚠️ 库层有同源约束 {@code ck_command_log_denied_shape}：
     * 被拒绝的行<strong>必须</strong> {@code exit_code is null} 且 {@code denied_rule} 非空。
     * 把这条形状做成工厂方法，让调用方<strong>不可能</strong>拼出一个库层会拒绝的组合。
     *
     * @param commandLogId 命令日志标识
     * @return 结果
     */
    public static CommandExecutionView denied(Long commandLogId) {
        return new CommandExecutionView(commandLogId, null, "", "", 0L, 0, false, true);
    }
}
