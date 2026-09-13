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
 * <p><strong>为什么这里没有 {@code @ApplicationModuleListener}（未完成项）</strong>：
 * M01 的 {@code @ApplicationModule} 使用默认类型 {@code Type.CLOSED}，
 * 其 {@code com.nexora.tenant.domain.event} 与 {@code com.nexora.tenant.api}
 * 均属于<strong>未导出</strong>类型。一旦本模块引用 {@code TenantCreatedEvent}，
 * {@code ApplicationModules.verify()} 会直接判定为非法模块依赖并使构建失败
 * （已用探针验证，报错为
 * {@code Module 'organization' depends on non-exposed type ... within module 'tenant'!}）。
 *
 * <p>因此本模块<strong>刻意不</strong>引入该引用。补齐订阅需要 M01 侧二选一：
 * <ol>
 *   <li>给 {@code com.nexora.tenant.api} 加 {@code @NamedInterface("api")}，
 *       给 {@code com.nexora.tenant.domain.event} 加
 *       {@code @NamedInterface("events")}，并在 M01 的 {@code @ApplicationModule}
 *       上声明 {@code allowedDependencies = {"organization::events"}}；或</li>
 *   <li>把 M01 的 {@code @ApplicationModule} 改为 {@code Type.OPEN}。</li>
 * </ol>
 * 两者都需改动 M01，超出本次「不得修改其它模块」的约束，故以 TODO 记录。
 * 订阅接入后只需新增一个 5 行的监听器调用
 * {@link #provisionForTenant(long, String, String, String)}，本类无需改动。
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
