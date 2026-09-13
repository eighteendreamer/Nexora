package com.nexora.organization.infrastructure;

import com.nexora.organization.application.OrganizationProvisioningService;
import com.nexora.tenant.domain.event.TenantCreatedEvent;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * 租户创建事件订阅者。
 *
 * <p>对应 {@code 01-module-design.md} §8.1 与 {@code 06-event-contract.md} §3
 * （设计决策 D33）：M01 创建租户后，本模块自动创建一个同名企业，
 * 使单实体客户在体验上仍是一对一，同时保留集团客户「一租户多企业」的表达能力。
 *
 * <p>跨模块边界：依赖的是 M01 通过 {@code @NamedInterface("events")} 暴露的
 * {@code com.nexora.tenant.domain.event} 包，属合法模块依赖（实施文档 §4.2 允许
 * 模块间通过 Domain Event 通信）；M01 的 domain.model / application / adapter
 * 仍不可触碰。
 *
 * <p>事务时机：{@link ApplicationModuleListener} 默认在发布方事务
 * <strong>提交后</strong>执行，避免订阅方在租户数据落库前读到不一致状态。
 *
 * <p>幂等：{@link OrganizationProvisioningService#provisionForTenant} 以企业编码
 * 保证幂等，事件被重复投递不会产生第二个企业。
 */
@Component
public class TenantCreatedEventListener {

    private final OrganizationProvisioningService provisioningService;

    public TenantCreatedEventListener(OrganizationProvisioningService provisioningService) {
        this.provisioningService = provisioningService;
    }

    /**
     * 处理租户创建事件。
     *
     * @param event 租户创建事件，携带 tenantId / code / name
     */
    @ApplicationModuleListener
    public void onTenantCreated(TenantCreatedEvent event) {
        provisioningService.provisionForTenant(
                event.tenantId(),
                event.code(),
                event.name(),
                OrganizationProvisioningService.SYSTEM_OPERATOR);
    }
}
