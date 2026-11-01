package com.nexora.notification.infrastructure;

import com.nexora.tenant.api.TenantQueryFacade;
import com.nexora.tenant.domain.event.TenantCreatedEvent;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * 租户创建事件订阅者 —— 给<strong>新租户</strong>补上告警通知的预置配置（O-59）。
 *
 * <h2>⚠️⚠️ 为什么启动初始化<u>不够</u></h2>
 * <p>{@link NotificationBootstrapInitializer} 只在<strong>应用启动时</strong>遍历一次租户。
 * 启动之后新建的租户，在下次重启之前<strong>仍然「告警没人收到」</strong> ——
 * 而「下次重启」可能是几周之后，且<strong>没有任何信号</strong>提示运维去重启。
 *
 * <p>⚠️ 这个缺口<strong>原建议里没有</strong>（只写了「启动初始化」）。实施时发现：
 * 按原方案做完，<strong>存量租户修好了、新租户照旧坏</strong>，而两者的症状完全一样。
 *
 * <h2>⚠️ 为什么收件人从 M01 再查一次，而不是用 {@code event.ownerUserId()}</h2>
 * <p>事件里带的是<strong>建租户那一刻</strong>的所有者，而 M01 的
 * {@code tenant_member} 才是权威事实（可能同时有多个所有者，也可能在创建时
 * 因为数据问题为空）。⚠️ <strong>两条路径读同一个来源</strong>，
 * 才不会出现「启动补齐的收件人」与「事件补齐的收件人」不一致。
 *
 * <h2>⚠️ 幂等</h2>
 * <p>补齐本身是「缺则补」，事件重复投递不会产生第二条模板或工作流。
 * <p>事务时机：{@link ApplicationModuleListener} 默认在发布方事务<strong>提交后</strong>执行，
 * 因此成员记录已经落库、查得到。
 */
@Component
public class NotificationTenantCreatedListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationTenantCreatedListener.class);

    private final NotificationBootstrapInitializer bootstrapInitializer;
    private final ObjectProvider<TenantQueryFacade> tenantFacadeProvider;

    /**
     * 构造。
     *
     * @param bootstrapInitializer 预置补齐（与启动路径同一份实现）
     * @param tenantFacadeProvider M01 查询门面（⚠️ {@code ObjectProvider}：模块可被禁用）
     */
    public NotificationTenantCreatedListener(
            NotificationBootstrapInitializer bootstrapInitializer,
            ObjectProvider<TenantQueryFacade> tenantFacadeProvider) {
        this.bootstrapInitializer = bootstrapInitializer;
        this.tenantFacadeProvider = tenantFacadeProvider;
    }

    /**
     * 处理租户创建事件。
     *
     * @param event 租户创建事件
     */
    @ApplicationModuleListener
    public void onTenantCreated(TenantCreatedEvent event) {
        TenantQueryFacade tenantFacade = tenantFacadeProvider.getIfAvailable();
        if (tenantFacade == null) {
            // ⚠️ M01 不可能「不可用」到发出这个事件 —— 但 provider 为 null 时
            //    宁可记 WARN 跳过，也不要在订阅方抛异常（那会回滚**发布方**的事务）。
            log.warn(
                    "M01 租户模块不可用，跳过租户 {} 的告警通知预置",
                    event.tenantId());
            return;
        }
        List<Long> ownerUserIds = tenantFacade.listActiveOwnerUserIds(event.tenantId());
        int created = bootstrapInitializer.ensureForTenant(event.tenantId(), ownerUserIds);
        log.info(
                "租户 {} 的告警通知预置完成：新增 {} 项，收件人 {} 个",
                event.tenantId(),
                created,
                ownerUserIds.size());
    }
}
