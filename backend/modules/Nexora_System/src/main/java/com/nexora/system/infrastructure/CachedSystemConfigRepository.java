package com.nexora.system.infrastructure;

import com.nexora.system.domain.model.ConfigKey;
import com.nexora.system.domain.model.SystemConfig;
import com.nexora.system.domain.repository.SystemConfigRepository;
import com.nexora.system.infrastructure.SysRedisCache.Entry;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Repository;

/**
 * 系统参数仓储的缓存装饰器。
 *
 * <p><strong>为什么装饰仓储而不是在门面里缓存</strong>：两级配置的回落发生在
 * {@code ConfigResolver} 内部，它读的是仓储。若把缓存放在门面上，
 * 回落过程中读到的<strong>平台默认那一行</strong>仍然每次都打库——而继承平台默认的
 * 租户恰恰是多数，等于缓存没做。装饰仓储能让租户行与平台行各自独立缓存，
 * 同时回落逻辑依然只有 {@code ConfigResolver} 一处实现。
 *
 * <p><strong>只缓存 {@link #find}</strong>：它是 {@code ConfigResolver} 的读路径，
 * 也就是热路径。{@link #findAll} 只被管理界面的列表查询用到（低频），
 * 缓存它反而要多维护一处失效点。
 *
 * <p><strong>只缓存「本租户自己的那一行」</strong>：租户键下不会出现平台默认值，
 * 因此平台默认变更只需失效平台（{@code tenantId = 0}）那一个键，
 * 不需要遍历所有租户（{@code 06-event-contract.md} §5）。
 *
 * <p><strong>写路径自己也失效</strong>：变更事件走 {@code AFTER_COMMIT} 失效，
 * 而启动初始化器直接写仓储、不发事件，靠这里的写路径失效兜住。
 */
@Primary
@Repository
public class CachedSystemConfigRepository implements SystemConfigRepository {

    private final SystemConfigRepository delegate;
    private final SysRedisCache cache;

    /**
     * 构造装饰器。
     *
     * @param delegate 被装饰的仓储实现（按 bean 名限定：容器里同时存在两个同类型 bean）
     * @param cache    配置读缓存
     */
    public CachedSystemConfigRepository(
            @Qualifier("systemConfigRepositoryImpl") SystemConfigRepository delegate,
            SysRedisCache cache) {
        this.delegate = delegate;
        this.cache = cache;
    }

    @Override
    public SystemConfig save(SystemConfig config) {
        SystemConfig saved = delegate.save(config);
        // 写路径即时失效：启动初始化器不发领域事件，只能靠这里
        cache.evict(SysCacheKeys.config(config.tenantId(), config.key().value()));
        return saved;
    }

    @Override
    public Optional<SystemConfig> find(long tenantId, ConfigKey key) {
        String cacheKey = SysCacheKeys.config(tenantId, key.value());
        Optional<Entry<SystemConfig>> cached = cache.get(cacheKey, SystemConfig.class);
        if (cached.isPresent()) {
            Entry<SystemConfig> entry = cached.get();
            return entry.present() ? Optional.of(entry.value()) : Optional.empty();
        }
        Optional<SystemConfig> loaded = delegate.find(tenantId, key);
        loaded.ifPresentOrElse(
                value -> cache.put(cacheKey, value),
                () -> cache.putAbsent(cacheKey));
        return loaded;
    }

    @Override
    public List<SystemConfig> findAll(long tenantId) {
        return delegate.findAll(tenantId);
    }

    @Override
    public boolean delete(long tenantId, ConfigKey key) {
        boolean deleted = delegate.delete(tenantId, key);
        if (deleted) {
            cache.evict(SysCacheKeys.config(tenantId, key.value()));
        }
        return deleted;
    }
}
