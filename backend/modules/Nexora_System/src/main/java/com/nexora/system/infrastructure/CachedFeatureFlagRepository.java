package com.nexora.system.infrastructure;

import com.nexora.system.domain.model.FeatureFlag;
import com.nexora.system.domain.model.FlagCode;
import com.nexora.system.domain.repository.FeatureFlagRepository;
import com.nexora.system.infrastructure.SysRedisCache.Entry;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Repository;

/**
 * 功能开关仓储的缓存装饰器。
 *
 * <p>与 {@link CachedSystemConfigRepository} 同一套路：装饰仓储让
 * {@code ConfigResolver#resolveFlag} 的两次读（平台行 + 租户行）各自命中缓存，
 * 而「平台硬关」的判定逻辑仍只在 {@code ConfigResolver} 里有一处实现。
 *
 * <p><strong>平台硬关的正确性依赖平台行的缓存可失效</strong>：平台行存在租户
 * {@code 0} 的键下，平台改开关只失效这一个键，所有租户下次读取都会重新判定——
 * 若把「最终是否生效」按租户缓存起来，平台紧急关停就可能在部分租户上延迟生效。
 */
@Primary
@Repository
public class CachedFeatureFlagRepository implements FeatureFlagRepository {

    private final FeatureFlagRepository delegate;
    private final SysRedisCache cache;

    /**
     * 构造装饰器。
     *
     * @param delegate 被装饰的仓储实现（按 bean 名限定：容器里同时存在两个同类型 bean）
     * @param cache    配置读缓存
     */
    public CachedFeatureFlagRepository(
            @Qualifier("featureFlagRepositoryImpl") FeatureFlagRepository delegate,
            SysRedisCache cache) {
        this.delegate = delegate;
        this.cache = cache;
    }

    @Override
    public FeatureFlag save(FeatureFlag flag) {
        FeatureFlag saved = delegate.save(flag);
        cache.evict(SysCacheKeys.flag(flag.tenantId(), flag.code().value()));
        return saved;
    }

    @Override
    public Optional<FeatureFlag> find(long tenantId, FlagCode code) {
        String cacheKey = SysCacheKeys.flag(tenantId, code.value());
        Optional<Entry<FeatureFlag>> cached = cache.get(cacheKey, FeatureFlag.class);
        if (cached.isPresent()) {
            Entry<FeatureFlag> entry = cached.get();
            return entry.present() ? Optional.of(entry.value()) : Optional.empty();
        }
        Optional<FeatureFlag> loaded = delegate.find(tenantId, code);
        loaded.ifPresentOrElse(
                value -> cache.put(cacheKey, value),
                () -> cache.putAbsent(cacheKey));
        return loaded;
    }

    @Override
    public List<FeatureFlag> findAll(long tenantId) {
        return delegate.findAll(tenantId);
    }
}
