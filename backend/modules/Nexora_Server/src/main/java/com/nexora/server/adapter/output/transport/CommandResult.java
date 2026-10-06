package com.nexora.server.adapter.output.transport;

import java.time.Duration;

/**
 * 一次命令执行的结果。
 *
 * <h2>⚠️ 输出<u>不脱敏</u> —— 它与「审计只存摘要」不矛盾</h2>
 * <table border="1">
 *   <caption>两个位置的不同处理</caption>
 *   <tr><th>位置</th><th>处理</th><th>理由</th></tr>
 *   <tr><td><strong>审计 / 命令日志</strong></td><td>只存 SHA-256 + 脱敏摘要</td>
 *       <td>§57「不写审计明文」；命令里可能含 {@code -p密码}</td></tr>
 *   <tr><td><strong>本次响应</strong></td><td><strong>原样返回</strong></td>
 *       <td>用户<strong>刚刚输入</strong>了这条命令，它对他不是秘密；
 *           截断/脱敏会让「看输出」这个功能失效</td></tr>
 * </table>
 *
 * <p><strong>判据</strong>：<em>「日志里不留」与「不还给本人」是两件事。</em>
 * 前者防「事后泄漏」，后者会破坏功能。
 *
 * @param exitCode     退出码
 * @param stdout       标准输出（**可能被截断**）
 * @param stderr       标准错误（**可能被截断**）
 * @param duration     耗时
 * @param outputBytes  实际输出字节数（截断前的总量）
 * @param truncated    是否被截断
 */
public record CommandResult(
        int exitCode,
        String stdout,
        String stderr,
        Duration duration,
        int outputBytes,
        boolean truncated) {

    /**
     * 命令是否成功（退出码为 0）。
     *
     * @return {@code true} 表示成功
     */
    public boolean succeeded() {
        return exitCode == 0;
    }
}
