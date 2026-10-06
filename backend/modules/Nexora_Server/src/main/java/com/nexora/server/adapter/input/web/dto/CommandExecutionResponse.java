package com.nexora.server.adapter.input.web.dto;

import com.nexora.server.application.CommandExecutionView;

/**
 * 命令执行响应（{@code 04-api-contract.md} §2.6）。
 *
 * <h2>⚠️⚠️ {@code stdout} / {@code stderr} <u>原样返回，不脱敏</u></h2>
 * <p>这与「审计只存摘要」<strong>不矛盾</strong>：
 * <table border="1">
 *   <caption>同一份输出在两处的处理</caption>
 *   <tr><th>位置</th><th>处理</th><th>理由</th></tr>
 *   <tr><td>审计 / 命令日志</td><td>只存 SHA-256 + 脱敏摘要</td><td>防「事后泄漏」</td></tr>
 *   <tr><td><strong>本次响应</strong></td><td><strong>原样</strong></td><td>用户<strong>刚刚输入</strong>了它；脱敏会让「看输出」失效</td></tr>
 * </table>
 *
 * <p><strong>判据：「日志里不留」与「不还给本人」是两件事。</strong>
 *
 * @param commandLogId 命令日志标识
 * @param exitCode     退出码；被拒绝时为 {@code null}
 * @param stdout       标准输出（原样）
 * @param stderr       标准错误（原样）
 * @param durationMs   耗时（毫秒）
 * @param outputBytes  输出字节数
 * @param truncated    输出是否被截断
 * @param denied       是否被危险命令策略拒绝
 */
public record CommandExecutionResponse(
        Long commandLogId,
        Integer exitCode,
        String stdout,
        String stderr,
        long durationMs,
        int outputBytes,
        boolean truncated,
        boolean denied) {

    /**
     * 从读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static CommandExecutionResponse from(CommandExecutionView view) {
        return new CommandExecutionResponse(
                view.commandLogId(), view.exitCode(), view.stdout(), view.stderr(),
                view.durationMs(), view.outputBytes(), view.truncated(), view.denied());
    }
}
