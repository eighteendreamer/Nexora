package com.nexora.server.application;

import java.time.Instant;

/**
 * 终端一次性票据（{@code 04-api-contract.md} §4.5）。
 *
 * <h2>⚠️ 为什么票据可以放 query string，而 {@code nexora-token} 不行</h2>
 * <table border="1">
 *   <caption>两个凭证的泄漏窗口</caption>
 *   <tr><th>凭证</th><th>有效期</th><th>次数</th><th>放 query 的后果</th></tr>
 *   <tr><td>{@code nexora-token}</td><td>长期会话</td><td>无限</td><td>❌ 进访问日志 / 浏览器历史 / Referer</td></tr>
 *   <tr><td>本票据</td><td><strong>60 秒</strong></td><td><strong>一次</strong></td><td>✅ 窗口极小</td></tr>
 * </table>
 *
 * <p>根因是<strong>浏览器的 WebSocket API 不能自定义请求头</strong>，
 * 因此令牌只能进 query string。用一次性票据把这个必然的暴露<strong>降到最小</strong>。
 *
 * @param ticket    票据值（放 WS 的 query string）
 * @param expiresAt 过期时间
 */
public record TerminalTicketView(String ticket, Instant expiresAt) {
}
