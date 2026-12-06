package com.nexora.organization.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.application.command.ChangeOrganizationStatusCommand;
import com.nexora.organization.application.command.CreateOrganizationCommand;
import com.nexora.organization.application.command.UpdateOrganizationCommand;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.model.Organization;
import com.nexora.organization.domain.model.OrganizationCode;
import com.nexora.organization.domain.model.OrganizationName;
import com.nexora.organization.domain.repository.OrganizationRepository;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 企业、团队、岗位写用例。
 *
 * <p>职责与 M01 一致——编排聚合、仓储与事件发布，本身不承载业务规则。
 * 规则在聚合中，这里只负责「按什么顺序调用谁」。
 *
 * <p>领域事件统一在<strong>持久化之后</strong>发布；订阅方默认 AFTER_COMMIT
 * （Spring Modulith 的 {@code @ApplicationModuleListener}），
 * 避免在数据落库前读到不一致状态。
 *
 * <p><strong>为什么拆成多个命令服务</strong>：实施文档 §51 要求单个 Service
 * 不超过 500 行，而本模块写用例数量（20+）是 M01 的三倍。拆分依据是
 * <strong>聚合边界</strong>——部门、员工、归属关系、邀请、团队、岗位各自成类，
 * 而非按代码行数随机切割。
 */
@Service
public class OrganizationCommandService {

    private static final Logger log = LoggerFactory.getLogger(OrganizationCommandService.class);

    private final OrganizationRepository organizationRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    public OrganizationCommandService(
            OrganizationRepository organizationRepository,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.organizationRepository = organizationRepository;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

    // ------------------------------------------------------------ 企业

    /**
     * 创建企业。
     *
     * <p>幂等语义（{@code 04-api-contract.md} §2.1）：编码已存在且企业未停用时
     * 返回既有企业而非报错，便于重试与并发创建。
     *
     * @param tenantId   租户标识
     * @param command    创建命令
     * @param operatorId 操作人
     * @return 新建或既有的企业
     */
    @Transactional
    public Organization createOrganization(
            long tenantId, CreateOrganizationCommand command, String operatorId) {
        OrganizationCode code = OrganizationCode.of(command.code());

        var existing = organizationRepository.findByCode(tenantId, code);
        if (existing.isPresent()) {
            Organization organization = existing.get();
            if (!organization.isActive()) {
                throw new NexoraException(
                        OrganizationErrorCode.ORGANIZATION_CODE_DUPLICATED,
                        "企业编码 " + code.value() + " 已被停用的企业占用，不可复用");
            }
            log.info("企业编码 {} 已存在，返回既有企业 id={}", code.value(), organization.getId());
            return organization;
        }

        Organization organization = Organization.create(
                tenantId,
                code,
                OrganizationName.of(command.name()),
                OrganizationName.ofNullable(command.shortName()),
                command.industry(),
                command.scale(),
                operatorId);
        organization.updateEnterpriseInfo(
                command.legalName(),
                command.creditCode(),
                command.website(),
                command.address(),
                command.contactName(),
                operatorId);
        organizationRepository.save(organization);
        CommandSupport.publish(eventPublisher, organization.pullDomainEvents());

        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.create",
                String.valueOf(organization.getId()),
                false,
                "创建企业 " + code.value());
        return organization;
    }

    /**
     * 修改企业名称、简称与画像。
     *
     * <p>PATCH 语义：为 {@code null} 的字段视为「未提供」而保持原值。
     * 编码不可修改（{@code 04-api-contract.md} §2.4）——编码是对外引用键，
     * 允许修改会让已引用它的外部系统静默失联。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param command        修改命令
     * @param operatorId     操作人
     * @return 修改后的企业
     */
    @Transactional
    public Organization updateOrganization(
            long tenantId,
            long organizationId,
            UpdateOrganizationCommand command,
            String operatorId) {
        Organization organization = requireOrganization(tenantId, organizationId);

        if (command.name() != null && !command.name().isBlank()) {
            organization.rename(
                    OrganizationName.of(command.name()),
                    command.shortName() == null
                            ? organization.getShortName()
                            : OrganizationName.of(command.shortName()),
                    operatorId);
        }
        organization.updateProfile(
                command.logoUrl() == null ? organization.getLogoUrl() : command.logoUrl(),
                command.industry() == null ? organization.getIndustry() : command.industry(),
                command.scale() == null ? organization.getScale() : command.scale(),
                operatorId);
        organization.updateEnterpriseInfo(
                command.legalName() == null ? organization.getLegalName() : command.legalName(),
                command.creditCode() == null ? organization.getCreditCode() : command.creditCode(),
                command.website() == null ? organization.getWebsite() : command.website(),
                command.address() == null ? organization.getAddress() : command.address(),
                command.contactName() == null ? organization.getContactName() : command.contactName(),
                operatorId);

        organizationRepository.save(organization);
        CommandSupport.publish(eventPublisher, organization.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.update",
                String.valueOf(organizationId),
                false,
                "修改企业资料 " + organization.getCode().value());
        return organization;
    }

    /**
     * 停用 / 启用企业（高危，需二次确认）。
     *
     * <p>停用后该企业下不可新增部门、团队、员工；已有数据仍可查询
     * （{@code 04-api-contract.md} §2.5）。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param command        状态变更命令
     * @param operatorId     操作人
     * @return 变更后的企业
     */
    @Transactional
    public Organization changeOrganizationStatus(
            long tenantId,
            long organizationId,
            ChangeOrganizationStatusCommand command,
            String operatorId) {
        CommandSupport.requireConfirmed(command.confirmed(), "变更企业状态");
        Organization organization = requireOrganization(tenantId, organizationId);
        String reason = command.reason() == null ? "" : command.reason();

        switch (command.action()) {
            case ENABLE -> organization.enable(reason, operatorId);
            case DISABLE -> organization.disable(reason, operatorId);
            default -> throw new NexoraException(
                    OrganizationErrorCode.ILLEGAL_STATUS_TRANSITION,
                    "不支持的状态变更动作：" + command.action());
        }

        organizationRepository.save(organization);
        CommandSupport.publish(eventPublisher, organization.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization." + command.action().name().toLowerCase(Locale.ROOT),
                String.valueOf(organizationId),
                true,
                reason);
        return organization;
    }

    // ------------------------------------------------------------ 内部

    /**
     * 断言企业存在且处于可用状态。
     *
     * <p>「企业停用后不可新增下级」这一不变式由聚合的
     * {@code assertActive} 承载，本方法只做「查不到就报 404」。
     * 供其它命令服务复用，保证只有一处实现。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 企业聚合
     */
    Organization requireActiveOrganization(long tenantId, long organizationId) {
        Organization organization = requireOrganization(tenantId, organizationId);
        organization.assertActive("在该企业下新增或变更组织数据");
        return organization;
    }

    /**
     * 断言企业存在。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 企业聚合
     */
    Organization requireOrganization(long tenantId, long organizationId) {
        return organizationRepository
                .findById(tenantId, organizationId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.ORGANIZATION_NOT_FOUND,
                        "企业不存在或不属于租户，id=" + organizationId));
    }
}
