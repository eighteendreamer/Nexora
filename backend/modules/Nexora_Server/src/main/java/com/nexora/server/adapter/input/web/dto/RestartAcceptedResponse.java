package com.nexora.server.adapter.input.web.dto;

/**
 * 重启受理响应（{@code 04-api-contract.md} §2.8）。
 *
 * <h2>⚠️ 它的 HTTP 状态是 <u>202</u>，不是 200</h2>
 * <p>重启是<strong>异步</strong>的：机器不会立刻回来。
 * 返回 200 会让前端以为「已经重启完了」，于是它立刻去查状态、
 * 拿到「连不上」并把<strong>正常现象</strong>显示成错误。
 *
 * <p>因此响应体里只有「已受理」，<strong>没有</strong>退出码 / 输出 ——
 * 那些要等机器回来才有，而那时是另一条路径（命令日志 / 连接测试）。
 *
 * @param accepted 是否已受理（恒为 {@code true}，字段存在是为了让前端显式判断）
 * @param serverId 服务器标识
 */
public record RestartAcceptedResponse(boolean accepted, long serverId) {
}
