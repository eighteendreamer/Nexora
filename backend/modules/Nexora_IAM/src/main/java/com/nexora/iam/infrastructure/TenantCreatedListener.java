package com.nexora.iam.infrastructure;

import com.nexora.iam.application.TenantProvisioningService;
import com.nexora.tenant.domain.event.TenantCreatedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * 租户创建事件订阅者。
 *
 * <p>对应 {@code 01-module-design.md} §9.1 与 {@code 06-event-contract.md} §3.1：
 * M01 创建租户后，本模块为该租户准备好内置角色，并把所有者角色分配给
 * {@code ownerUserId}。
 *
 * <p>依赖的是 M01 通过 {@code @NamedInterface("events")} 暴露的
 * {@code com.nexora.tenant.domain.event} 包，属实施文档 §4.2 允许的 Domain Event 通信。
 *
 * <p>事务时机：{@link ApplicationModuleListener} 默认在发布方事务<strong>提交后</strong>
 * 执行，避免租户数据尚未落库就开始建角色。
 *
 * <p>幂等：内置角色按编码「缺则补」，角色分配按
 * {@code (userId, roleId, scopeId)} 判重，事件重复投递不会产生第二条分配。
 */
@Component
public class TenantCreatedListener {

    private static final Logger log = LoggerFactory.getLogger(TenantCreatedListener.class);

    private final BuiltInRoleProvisioner builtInRoleProvisioner;
    private final TenantProvisioningService tenantProvisioningService;

    public TenantCreatedListener(
            BuiltInRoleProvisioner builtInRoleProvisioner,
            TenantProvisioningService tenantProvisioningService) {
        this.builtInRoleProvisioner = builtInRoleProvisioner;
        this.tenantProvisioningService = tenantProvisioningService;
    }

    /**
     * 处理租户创建事件。
     *
     * @param event 租户创建事件
     */
    @ApplicationModuleListener
    public void onTenantCreated(TenantCreatedEvent event) {
        // 先备好内置角色：TENANT_OWNER 必须存在，否则分配会因找不到角色而跳过
        builtInRoleProvisioner.ensureForTenant(event.tenantId());

        tenantProvisioningService
                .provisionTenantOwner(event.tenantId(), event.ownerUserId())
                .ifPresentOrElse(
                        assignment ->
                                log.info(
                                        "租户 {} 的所有者角色已分配：assignmentId={}",
                                        event.tenantId(),
                                        assignment.id()),
                        () ->
                                log.info(
                                        "租户 {} 未建立所有者分配（账号不存在、非数值标识或已分配），"
                                                + "待账号建立后可手工补齐",
                                        event.tenantId()));
    }
}
