package com.nexora.organization.application;

import com.nexora.organization.application.command.CreateOrganizationCommand;
import com.nexora.organization.domain.model.Organization;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 租户初始化企业用例。
 *
 * <p>对应 {@code 01-module-design.md} §8.1 与 {@code 06-event-contract.md} §3：
 * M01 发布 {@code TenantCreatedEvent} 后，本模块订阅并创建同名企业
 * （设计决策 D33）。本类承载该能力的<strong>业务部分</strong>，
 * 与事件机制解耦，因此可独立测试、也可被运维脚本直接调用做历史数据补齐。
 *
 * <p>事件订阅由 {@link com.nexora.organization.infrastructure.TenantCreatedEventListener}
 * 承担——M01 已通过 {@code @NamedInterface} 暴露 {@code com.nexora.tenant.api} 与
 * {@code com.nexora.tenant.domain.event}，跨模块依赖 {@code TenantCreatedEvent} 合法。
 * 本类只承载业务部分，与事件机制解耦，因此可独立测试，也可被运维脚本直接调用做历史数据补齐。
 */
@Service
public class OrganizationProvisioningService {

    private static final Logger log =
            LoggerFactory.getLogger(OrganizationProvisioningService.class);

    /** 系统操作人标识，用于事件驱动的自动创建，便于在审计中与人工操作区分。 */
    public static final String SYSTEM_OPERATOR = "system";

    private final OrganizationCommandService organizationCommandService;

    public OrganizationProvisioningService(OrganizationCommandService organizationCommandService) {
        this.organizationCommandService = organizationCommandService;
    }

    /**
     * 为新租户创建默认企业。
     *
     * <p>幂等：企业编码已存在且未停用时返回既有企业，因此
     * {@code TenantCreatedEvent} 被重复投递不会产生第二个企业
     * （{@code 06-event-contract.md} §1：订阅方必须自行保证幂等）。
     *
     * @param tenantId   租户标识
     * @param tenantCode 租户编码，直接作为默认企业编码（两者格式规则兼容）
     * @param tenantName 租户名称，作为默认企业名称
     * @param operatorId 操作人；事件驱动场景传 {@link #SYSTEM_OPERATOR}
     * @return 新建或既有的企业
     */
    @Transactional
    public Organization provisionForTenant(
            long tenantId, String tenantCode, String tenantName, String operatorId) {
        Objects.requireNonNull(tenantCode, "租户编码不能为空");
        Objects.requireNonNull(tenantName, "租户名称不能为空");

        Organization organization = organizationCommandService.createOrganization(
                tenantId,
                new CreateOrganizationCommand(tenantCode, tenantName, null, null, null),
                operatorId == null ? SYSTEM_OPERATOR : operatorId);
        log.info("租户 {} 的默认企业已就绪，organizationId={}", tenantId, organization.getId());
        return organization;
    }
}
