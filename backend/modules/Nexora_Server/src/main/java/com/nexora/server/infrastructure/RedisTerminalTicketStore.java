package com.nexora.server.infrastructure;

import com.nexora.server.domain.repository.TerminalTicketPort;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link TerminalTicketPort} 的 Redis 实现（<strong>全仓唯一实现</strong>）。
 *
 * <h2>⚠️⚠️ 用 {@code GETDEL} 保证「取用即删」与「校验通过」原子</h2>
 * <p>本类用 {@code opsForValue().getAndDelete(key)}（Redis {@code GETDEL}），
 * <strong>不是</strong> {@code get} + {@code delete}。
 *
 * <p>两者的差别在并发下才显现：{@code get + delete} 时两个 WS 连接可以
 * <strong>同时读到同一个票据</strong>并都通过校验 ——
 * 那时票据就<strong>不是一次性的</strong>，而「一次性」是它存在的全部理由。
 *
 * <p>⚠️ <strong>{@code GETDEL} 需要 Redis ≥ 6.2</strong>。
 * 本项目的基础设施（本机 {@code bigdata-major} 容器）满足该版本。
 *
 * <h2>⚠️ 票据值用 {@link SecureRandom}，不用 {@code UUID.randomUUID()}</h2>
 * <p>两者的熵都够，但 {@code UUID} 的版本位是<strong>可预测的</strong>
 * （版本号、变体位固定），而票据是一个<strong>凭它就能建立终端会话</strong>的凭证。
 * 用 32 字节安全随机、Base64 URL-safe 无填充编码，得到 43 字符。
 *
 * <h2>⚠️ 载荷里存 {@code epochMilli} 而不是 ISO 字符串</h2>
 * <p>避免依赖 JSON 库对 {@code java.time} 的模块注册状态 ——
 * 若某次升级让 {@code JavaTimeModule} 不再默认注册，
 * 序列化会<strong>在运行时</strong>失败，而失败点是「签发票据」这个低频路径，
 * 容易被漏测。存毫秒数没有这个前提。
 */
@Component("redisTerminalTicketStore")
public class RedisTerminalTicketStore implements TerminalTicketPort {

    /** 键前缀（{@code 01-module-design.md} D6：{@code terminal-ticket:{ticket}}）。 */
    private static final String KEY_PREFIX = "terminal-ticket:";

    /** 默认有效期（{@code 00-scope.md} D7：60 秒）。 */
    public static final Duration DEFAULT_TTL = Duration.ofSeconds(60);

    /** 票据的随机字节数（32 字节 → Base64 无填充 43 字符）。 */
    private static final int TICKET_BYTES = 32;

    /** 安全随机源（线程安全，可共享）。 */
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate redisTemplate;
    private final JsonMapper jsonMapper;

    /**
     * 构造。
     *
     * @param redisTemplate Redis 字符串模板
     * @param jsonMapper    JSON 编解码器（与 M04 的 {@code SysRedisCache} 同一个 bean）
     */
    public RedisTerminalTicketStore(StringRedisTemplate redisTemplate, JsonMapper jsonMapper) {
        this.redisTemplate = redisTemplate;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public Ticket issue(long tenantId, long serverId, String userId, Duration ttl) {
        Duration effective = (ttl == null || ttl.isZero() || ttl.isNegative()) ? DEFAULT_TTL : ttl;
        String value = newTicketValue();
        Instant expiresAt = Instant.now().plus(effective);
        Payload payload = new Payload(tenantId, serverId, userId, expiresAt.toEpochMilli());
        redisTemplate.opsForValue().set(KEY_PREFIX + value, jsonMapper.writeValueAsString(payload), effective);
        return new Ticket(value, tenantId, serverId, userId, expiresAt);
    }

    @Override
    public Optional<Ticket> consume(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        // ⚠️ GETDEL —— 取出与删除是**一个**原子操作
        String raw = redisTemplate.opsForValue().getAndDelete(KEY_PREFIX + value);
        if (raw == null) {
            return Optional.empty();
        }
        Payload payload = jsonMapper.readValue(raw, Payload.class);
        Instant expiresAt = Instant.ofEpochMilli(payload.expiresAtEpochMilli());
        // Redis 的 TTL 已经兜底过期，这里再判一次是为了防御
        // 「Redis 没配 maxmemory-policy 时键被手动延长」这类异常情况
        if (!expiresAt.isAfter(Instant.now())) {
            return Optional.empty();
        }
        return Optional.of(new Ticket(
                value, payload.tenantId(), payload.serverId(), payload.userId(), expiresAt));
    }

    /**
     * 生成票据值（32 字节安全随机 → Base64 URL-safe 无填充）。
     *
     * @return 票据值
     */
    private static String newTicketValue() {
        byte[] bytes = new byte[TICKET_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * Redis 里的票据载荷。
     *
     * @param tenantId            租户标识
     * @param serverId            服务器标识
     * @param userId              操作人标识
     * @param expiresAtEpochMilli 过期时间（epoch 毫秒）
     */
    private record Payload(long tenantId, long serverId, String userId, long expiresAtEpochMilli) {
    }
}
