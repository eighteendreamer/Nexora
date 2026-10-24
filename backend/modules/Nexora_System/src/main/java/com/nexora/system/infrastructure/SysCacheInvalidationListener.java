package com.nexora.system.infrastructure;

import com.nexora.system.domain.event.ConfigChangedEvent;
import com.nexora.system.domain.event.CustomFieldDefinitionChangedEvent;
import com.nexora.system.domain.event.DictionaryChangedEvent;
import com.nexora.system.domain.event.FeatureFlagChangedEvent;
import com.nexora.system.domain.event.MenuCatalogChangedEvent;
import com.nexora.system.domain.event.ModuleToggledEvent;
import com.nexora.system.domain.event.ThemeChangedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 配置缓存失效监听器。
 *
 * <p>本模块的配置读的是 Redis 缓存，因此领域事件是<strong>缓存一致性的唯一手段</strong>
 * （{@code 06-event-contract.md} §5）。每一个事件都对应一个明确的缓存键，
 * 本类就是「事件 → 键」的完整映射表：新增缓存类型时必须同时在这里补一行，
 * 否则那条缓存永远不会被失效。
 *
 * <p><strong>为什么是 {@code AFTER_COMMIT} 而不是普通 {@code @EventListener}</strong>：
 * 事件是在写事务内发布的，此时数据还没提交。若在事务内失效缓存，紧接着的读
 * （同一事务里的回查、或并发线程）会把<strong>未提交或旧的数据</strong>重新写进缓存，
 * 而失效动作已经用完了——脏数据会一直留到 TTL 到期。等提交后再失效，
 * 事务期间被写进缓存的任何中间状态都会被这一次失效清掉。
 *
 * <p><strong>平台默认变更只需失效平台那一个键</strong>：租户级缓存里不冗余存平台默认值
 * （见 {@code SysRedisCache}），因此 {@code tenantId = 0} 的事件天然只失效一个键，
 * 不需要遍历所有租户。{@code fallbackExecution = true} 保证没有事务时（如手工发事件）
 * 失效依然会执行——失效漏掉比多执行一次危险得多。
 */
@Component
public class SysCacheInvalidationListener {

    private static final Logger log = LoggerFactory.getLogger(SysCacheInvalidationListener.class);

    private final SysRedisCache cache;

    /**
     * 构造监听器。
     *
     * @param cache 配置读缓存
     */
    public SysCacheInvalidationListener(SysRedisCache cache) {
        this.cache = cache;
    }

    /**
     * 系统参数变更：失效该租户该键。
     *
     * @param event 系统参数变更事件
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onConfigChanged(ConfigChangedEvent event) {
        evict(SysCacheKeys.config(event.tenantId(), event.key()), "系统参数", event.key());
    }

    /**
     * 功能开关变更：失效该租户该编码。
     *
     * <p>平台开关（{@code tenantId = 0}）变更时只失效平台键——租户键下存的是租户
     * 自己的那一行，仍然有效；而「平台硬关」的判定每次都会重新读平台行，
     * 因此紧急关停能立刻对所有租户生效。
     *
     * @param event 功能开关变更事件
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onFeatureFlagChanged(FeatureFlagChangedEvent event) {
        evict(SysCacheKeys.flag(event.tenantId(), event.code()), "功能开关", event.code());
    }

    /**
     * 字典变更：失效该租户该字典类型。
     *
     * @param event 字典变更事件
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDictionaryChanged(DictionaryChangedEvent event) {
        evict(SysCacheKeys.dictionary(event.tenantId(), event.typeCode()), "字典", event.typeCode());
    }

    /**
     * 自定义字段定义变更：失效该租户该业务对象类型的定义缓存。
     *
     * <p>只失效定义：取值（{@code /custom-field-values}）刻意不缓存——
     * 取值随业务数据变化且没有对应事件，缓存它等于制造一条无法失效的脏数据路径。
     *
     * @param event 字段定义变更事件
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onCustomFieldDefinitionChanged(CustomFieldDefinitionChangedEvent event) {
        evict(
                SysCacheKeys.customField(event.tenantId(), event.entityType()),
                "自定义字段定义",
                event.entityType());
    }

    /**
     * 菜单目录变更：失效菜单树。
     *
     * <p>菜单是平台级元数据，只有一个键要失效，与操作类型（增 / 改 / 删）无关——
     * 任何一条菜单变化都会改变整棵树。
     *
     * @param event 菜单目录变更事件
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onMenuCatalogChanged(MenuCatalogChangedEvent event) {
        evict(SysCacheKeys.menuTree(), "菜单目录", event.code());
    }

    /**
     * 模块启停：失效模块列表。
     *
     * @param event 模块启停事件
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onModuleToggled(ModuleToggledEvent event) {
        evict(SysCacheKeys.moduleList(), "模块注册", event.moduleName());
    }

    /**
     * 主题变更：失效该租户该主题编码。
     *
     * <p>⚠️ **本方法是 O-6 的另一半**：{@code ThemeChangedEvent} 此前**零订阅方**
     * ——「主题变更」发出去没有任何人响应，读的仍是数据库。
     * 加上 {@code CachedThemeRepository} 之后，「读缓存 + 变更精确失效」这条链才闭合。
     *
     * <p>平台级主题（{@code tenantId = 0}）变更只失效平台那一个键 ——
     * 租户级缓存里不冗余存平台默认值（见 {@code SysRedisCache}），这是键格式本身保证的。
     *
     * @param event 主题变更事件
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onThemeChanged(ThemeChangedEvent event) {
        evict(SysCacheKeys.theme(event.tenantId(), event.themeCode()), "主题", event.themeCode());
    }

    private void evict(String key, String type, String subject) {
        cache.evict(key);
        log.debug("缓存已失效：类型={}，对象={}，键={}", type, subject, key);
    }
}
