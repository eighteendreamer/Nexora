package com.nexora.system.infrastructure;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 配置读缓存的 Redis 访问层。
 *
 * <p>配置是每个请求都可能读的数据（Feature Flag、系统参数尤甚），必须缓存；
 * 但<strong>配置变更极少</strong>，所以用「读缓存 + 变更时精确失效」而不是定时刷新——
 * 定时刷新会让配置变更延迟生效，而运维改配置时最不能忍的就是「改了没反应」
 * （{@code 01-module-design.md} §8）。
 *
 * <p><strong>缓存不可用时直读数据库，不阻断业务</strong>：Redis 是性能设施，
 * 不是正确性依赖。Redis 挂掉时本类把读写都降级为「未命中 / 不写入」并记 WARN，
 * 由调用方回落到数据库。反过来说，<strong>任何把缓存故障升级成业务故障的实现
 * 都是错的</strong>——一次 Redis 抖动不该让全站读不到配置。
 *
 * <p><strong>空值缓存</strong>：查不到的行也会写入一个「已知不存在」标记
 * （见 {@link Entry#absent()}）。没有它，一个未配置的键每次读取都要回落到数据库，
 * 缓存等于没做；而这类「未配置」的键在两级配置里恰恰是多数。
 *
 * <p><strong>租户级缓存不冗余存平台默认值</strong>：本类只按调用方给的键存原样数据，
 * 租户键下永远是<strong>该租户自己的那一行</strong>（或「该租户没有这一行」的标记），
 * 平台默认值只存在租户 {@code 0} 的键下。这样平台默认变更只需失效平台那一个键，
 * 天然避免「遍历所有租户」（{@code 06-event-contract.md} §5）。
 *
 * <p>TTL 是一道兜底：Redis 的存活周期长于应用进程，若某次失效因故障没执行成功，
 * 兜底过期能让脏数据自行消失，而不是一直留到下次重启。
 */
@Component
public class SysRedisCache {

    private static final Logger log = LoggerFactory.getLogger(SysRedisCache.class);

    /**
     * 「已知不存在」标记。
     *
     * <p>取值刻意不是合法 JSON（JSON 载荷一定以 {@code {} 或 {@code [} 开头），
     * 因此不会与真实载荷冲突。
     */
    private static final String ABSENT_MARKER = "__nexora_absent__";

    private final StringRedisTemplate redisTemplate;
    private final JsonMapper jsonMapper;
    private final Duration ttl;

    /**
     * 构造缓存访问层。
     *
     * @param redisTemplate Redis 字符串模板
     * @param jsonMapper    JSON 编解码器（缓存载荷统一用 JSON 文本）
     * @param ttlSeconds    兜底过期秒数
     */
    public SysRedisCache(
            StringRedisTemplate redisTemplate,
            JsonMapper jsonMapper,
            @Value("${nexora.system.cache.ttl-seconds:600}") long ttlSeconds) {
        this.redisTemplate = redisTemplate;
        this.jsonMapper = jsonMapper;
        this.ttl = Duration.ofSeconds(ttlSeconds);
    }

    /**
     * 读单个对象。
     *
     * @param key       缓存键
     * @param valueType 值类型
     * @param <T>       值类型
     * @return 缓存未命中（或缓存不可用）时为空；命中时返回条目，条目内部再区分
     *     「有值」与「已知不存在」
     */
    public <T> Optional<Entry<T>> get(String key, Class<T> valueType) {
        Optional<String> raw = readRaw(key);
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        String payload = raw.get();
        if (ABSENT_MARKER.equals(payload)) {
            return Optional.of(Entry.absent());
        }
        try {
            return Optional.of(Entry.of(jsonMapper.readValue(payload, valueType)));
        } catch (JacksonException malformed) {
            // 缓存内容坏了（如载荷结构变更）不该让业务报错：清掉它，本次直读数据库
            log.warn("缓存载荷无法解析，已清除并按未命中处理：key={}，原因={}", key, malformed.getMessage());
            evict(key);
            return Optional.empty();
        }
    }

    /**
     * 读对象列表。
     *
     * <p>用数组类型而不是泛型集合类型：调用方传 {@code X[].class} 即可，
     * 不需要在缓存层引入泛型类型构造，少一层容易写错的机制。
     *
     * @param key              缓存键
     * @param elementArrayType 元素数组类型，如 {@code Foo[].class}
     * @param <T>              元素类型
     * @return 缓存未命中（或缓存不可用）时为空；命中时返回条目
     */
    public <T> Optional<Entry<List<T>>> getList(String key, Class<T[]> elementArrayType) {
        Optional<String> raw = readRaw(key);
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        String payload = raw.get();
        if (ABSENT_MARKER.equals(payload)) {
            return Optional.of(Entry.absent());
        }
        try {
            return Optional.of(Entry.of(List.of(jsonMapper.readValue(payload, elementArrayType))));
        } catch (JacksonException malformed) {
            log.warn("缓存载荷无法解析，已清除并按未命中处理：key={}，原因={}", key, malformed.getMessage());
            evict(key);
            return Optional.empty();
        }
    }

    /**
     * 写入取值。
     *
     * @param key   缓存键
     * @param value 取值
     */
    public void put(String key, Object value) {
        String payload;
        try {
            payload = jsonMapper.writeValueAsString(value);
        } catch (JacksonException unexpected) {
            // 编码失败只意味着「这次不缓存」，不影响业务
            log.warn("缓存载荷无法编码，本次不写缓存：key={}，原因={}", key, unexpected.getMessage());
            return;
        }
        write(key, payload);
    }

    /**
     * 写入「已知不存在」标记。
     *
     * @param key 缓存键
     */
    public void putAbsent(String key) {
        write(key, ABSENT_MARKER);
    }

    /**
     * 失效一个键。
     *
     * @param key 缓存键
     */
    public void evict(String key) {
        try {
            redisTemplate.delete(key);
        } catch (DataAccessException unavailable) {
            log.warn("缓存不可用，本次失效未执行（将由 TTL 兜底）：key={}，原因={}",
                    key, unavailable.getMessage());
        }
    }

    private Optional<String> readRaw(String key) {
        try {
            return Optional.ofNullable(redisTemplate.opsForValue().get(key));
        } catch (DataAccessException unavailable) {
            log.warn("缓存不可用，本次直读数据库：key={}，原因={}", key, unavailable.getMessage());
            return Optional.empty();
        }
    }

    private void write(String key, String payload) {
        try {
            redisTemplate.opsForValue().set(key, payload, ttl);
        } catch (DataAccessException unavailable) {
            log.warn("缓存不可用，本次未写缓存：key={}，原因={}", key, unavailable.getMessage());
        }
    }

    /**
     * 缓存条目。
     *
     * <p>把「查到了但没有值」与「没查到缓存」分开表达是必要的：前者应当直接返回空，
     * 后者才需要回落到数据库。用 {@code Optional} 的嵌套表达会很难读，因此单列一个类型。
     *
     * @param present 是否已知存在（{@code false} 表示「已知不存在」）
     * @param value   取值，{@code present = false} 时为 {@code null}
     * @param <T>     值类型
     */
    public record Entry<T>(boolean present, T value) {

        /**
         * 构造「有值」条目。
         *
         * @param value 取值
         * @param <T>   值类型
         * @return 条目
         */
        public static <T> Entry<T> of(T value) {
            return new Entry<>(true, value);
        }

        /**
         * 构造「已知不存在」条目。
         *
         * @param <T> 值类型
         * @return 条目
         */
        public static <T> Entry<T> absent() {
            return new Entry<>(false, null);
        }
    }
}
