package com.nexora.server.domain.repository;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * 终端一次性票据的存取端口（{@code 00-scope.md} D7 / {@code 01-module-design.md} D6）。
 *
 * <h2>⚠️⚠️ 「取用即删」必须与「校验通过」<u>原子</u></h2>
 * <p>若实现是「先读、校验、再删」，两个并发的 WS 连接可以<strong>同时</strong>通过校验 ——
 * 那就<strong>不是一次性</strong>了，而票据的整个安全价值都建立在「只能用一次」上。
 *
 * <p>因此 {@link #consume(String)} 的实现<strong>必须</strong>用 Redis 的
 * {@code GETDEL}（或 Lua 脚本），而不是 {@code get} + {@code delete}。
 * <p>接口只声明语义，原子性由实现保证 —— 这也是把它做成端口而不是
 * 「在服务里直接调 Redis」的理由：<strong>原子性是一个可以被断言的实现约束</strong>。
 *
 * <h2>⚠️ 票据只绑三个维度，且三个全对才有效</h2>
 * <p>{@code (tenantId, serverId, userId)} —— 缺任何一个都可能被
 * 「换个 serverId 重放」或「跨租户重放」。
 *
 * <p>⚠️ <strong>{@code userId} 是 {@code String} 而不是 {@code long}</strong>：
 * 平台统一用 {@code CurrentOperatorResolver.resolve()} 取操作人，
 * 它返回的就是字符串（Sa-Token 的 loginId）。
 * 本模块<strong>不自己定义一套「用户 id」</strong> ——
 * 那会与审计里的 {@code createdBy} 变成两个不同的标识空间。
 */
public interface TerminalTicketPort {

    /**
     * 签发一张票据。
     *
     * <p>⚠️ <strong>票据值由实现生成</strong>（安全随机），不由调用方传入 ——
     * 让「随机源只有一处」，避免某个调用方用了弱随机。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @param userId   操作人标识（来自会话，**不是请求参数**）
     * @param ttl      有效期（{@code 00-scope} D7：60 秒）
     * @return 已签发的票据（含票据值）
     */
    Ticket issue(long tenantId, long serverId, String userId, Duration ttl);

    /**
     * 取用一张票据（<strong>原子地「取出并删除」</strong>）。
     *
     * @param value 票据值
     * @return 票据；不存在 / 已过期 / 已被取用过时为空
     */
    Optional<Ticket> consume(String value);

    /**
     * 一张票据。
     *
     * @param value     票据值（客户端持有，放 WS 的 query string）
     * @param tenantId  租户标识
     * @param serverId  服务器标识
     * @param userId    操作人标识
     * @param expiresAt 过期时间
     */
    record Ticket(String value, long tenantId, long serverId, String userId, Instant expiresAt) {

        /**
         * 是否已过期。
         *
         * @param now 当前时间
         * @return {@code true} 表示已过期
         */
        public boolean expiredAt(Instant now) {
            return !now.isBefore(expiresAt);
        }
    }
}
