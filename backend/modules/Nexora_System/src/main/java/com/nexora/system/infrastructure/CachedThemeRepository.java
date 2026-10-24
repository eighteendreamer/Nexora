package com.nexora.system.infrastructure;

import com.nexora.system.domain.model.Theme;
import com.nexora.system.domain.model.ThemeCode;
import com.nexora.system.domain.repository.ThemeRepository;
import com.nexora.system.infrastructure.SysRedisCache.Entry;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Repository;

/**
 * 主题仓储的缓存装饰器（**O-6 的落地**）。
 *
 * <h2>⚠️ 它补的是什么</h2>
 * <p>O-6 的原文：「主题变更会发 {@code ThemeChangedEvent}，但**没有订阅者**，读的仍是数据库」。
 * 实测（2026-10-25）三条证据一致：① {@code ThemeChangedEvent} **只有发布方、零订阅方**；
 * ② {@code ThemeQueryService} 每次直读 {@code themeRepository}；③ 本模块已有
 * **4 个 {@code Cached*Repository}** + 一个 {@code SysCacheInvalidationListener}，
 * **主题是唯一没接入这个模式的读路径**。
 *
 * <p>⇒ 这不是「要不要做缓存」的新决策 —— 平台的设计早已写明
 * （{@code SysRedisCache} 的类注释：「配置是每个请求都可能读的数据……必须缓存；
 * 但**配置变更极少**，所以用**读缓存 + 变更时精确失效**而不是定时刷新」）。
 * 本类只是把一个**已经漏掉的读路径**接进现成模式。
 *
 * <h2>⚠️ 与 {@code CachedSystemConfigRepository} 同一形状（照抄结构，不另创机制）</h2>
 * <ul>
 *   <li><b>装饰仓储而不是在门面里缓存</b>：两级回落（租户行 → 平台默认行）发生在
 *       {@code ThemeQueryService} 内部，它读的是仓储。若缓存放在门面上，
 *       回落过程中读到的<b>平台默认那一行</b>仍每次都打库 —— 而继承平台默认的租户
 *       恰恰是多数，等于缓存没做。</li>
 *   <li><b>只缓存 {@link #find}</b>：它是两级回落的读路径（热路径）。
 *       {@link #findAll} 只被管理界面的列表查询用到（低频），缓存它反而多一处失效点。</li>
 *   <li><b>只缓存「本租户自己的那一行」</b>：租户键下不会出现平台默认值，
 *       因此平台默认变更只需失效平台（{@code tenantId = 0}）那一个键，
 *       不需要遍历所有租户（`06-event-contract.md` §5）。</li>
 *   <li><b>写路径自己也失效</b>：变更事件走 {@code AFTER_COMMIT} 失效，
 *       而启动初始化器直接写仓储、不发事件，靠这里的写路径失效兜住。</li>
 * </ul>
 *
 * @see SysCacheInvalidationListener#onThemeChanged
 */
@Primary
@Repository
public class CachedThemeRepository implements ThemeRepository {

    private final ThemeRepository delegate;
    private final SysRedisCache cache;

    /**
     * 构造装饰器。
     *
     * @param delegate 被装饰的仓储实现（按 bean 名限定：容器里同时存在两个同类型 bean）
     * @param cache    配置读缓存
     */
    public CachedThemeRepository(
            @Qualifier("themeRepositoryImpl") ThemeRepository delegate, SysRedisCache cache) {
        this.delegate = delegate;
        this.cache = cache;
    }

    @Override
    public Theme save(Theme theme) {
        Theme saved = delegate.save(theme);
        // 写路径即时失效：启动初始化器不发领域事件，只能靠这里
        cache.evict(SysCacheKeys.theme(theme.tenantId(), theme.code().value()));
        return saved;
    }

    @Override
    public Optional<Theme> find(long tenantId, ThemeCode code) {
        String cacheKey = SysCacheKeys.theme(tenantId, code.value());
        Optional<Entry<Theme>> cached = cache.get(cacheKey, Theme.class);
        if (cached.isPresent()) {
            Entry<Theme> entry = cached.get();
            return entry.present() ? Optional.of(entry.value()) : Optional.empty();
        }
        Optional<Theme> loaded = delegate.find(tenantId, code);
        // ⚠️ 空值也缓存（`putAbsent`）：两级回落里「该租户没有这一行」是**多数情况**，
        //    不缓存它等于每次读都回落到数据库 —— 与 `CachedSystemConfigRepository` 同理。
        loaded.ifPresentOrElse(value -> cache.put(cacheKey, value), () -> cache.putAbsent(cacheKey));
        return loaded;
    }

    @Override
    public List<Theme> findAll(long tenantId) {
        // 低频（管理界面列表），刻意不缓存 —— 与 `CachedSystemConfigRepository.findAll` 一致
        return delegate.findAll(tenantId);
    }
}
