package com.nexora.system.infrastructure;

import com.nexora.system.domain.model.ModuleRegistration;
import com.nexora.system.domain.repository.ModuleRegistrationRepository;
import com.nexora.system.infrastructure.SysRedisCache.Entry;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Repository;

/**
 * 模块注册仓储的缓存装饰器。
 *
 * <p>只缓存 {@link #findAll}（管理界面的模块列表，每次打开系统设置都要读），
 * 平台级单键 {@code nexora:sys:module:0:all}。
 *
 * <p><strong>为什么值得缓存</strong>：启停状态变更极少，而读取频繁；
 * 更关键的是启停是<strong>运维紧急动作</strong>——停用某个出问题的模块时，
 * 界面必须立刻反映新状态，因此失效路径必须精确且确定，缓存反而让这条路径可验证。
 *
 * <p>{@link #find} 不缓存：它是启停写用例的前置校验，低频且必须读到最新状态。
 */
@Primary
@Repository
public class CachedModuleRegistrationRepository implements ModuleRegistrationRepository {

    private final ModuleRegistrationRepository delegate;
    private final SysRedisCache cache;

    /**
     * 构造装饰器。
     *
     * @param delegate 被装饰的仓储实现（按 bean 名限定：容器里同时存在两个同类型 bean）
     * @param cache    配置读缓存
     */
    public CachedModuleRegistrationRepository(
            @Qualifier("moduleRegistrationRepositoryImpl") ModuleRegistrationRepository delegate,
            SysRedisCache cache) {
        this.delegate = delegate;
        this.cache = cache;
    }

    @Override
    public ModuleRegistration save(ModuleRegistration registration) {
        ModuleRegistration saved = delegate.save(registration);
        // 写路径即时失效：启动初始化器同步模块注册时不发领域事件
        cache.evict(SysCacheKeys.moduleList());
        return saved;
    }

    @Override
    public Optional<ModuleRegistration> find(String moduleName) {
        return delegate.find(moduleName);
    }

    @Override
    public List<ModuleRegistration> findAll() {
        String cacheKey = SysCacheKeys.moduleList();
        Optional<Entry<List<ModuleRegistration>>> cached =
                cache.getList(cacheKey, ModuleRegistration[].class);
        if (cached.isPresent()) {
            Entry<List<ModuleRegistration>> entry = cached.get();
            return entry.present() ? entry.value() : List.of();
        }
        List<ModuleRegistration> loaded = delegate.findAll();
        cache.put(cacheKey, loaded);
        return loaded;
    }
}
