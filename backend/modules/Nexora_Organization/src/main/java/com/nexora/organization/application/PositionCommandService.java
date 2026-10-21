package com.nexora.organization.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.application.command.CreatePositionCommand;
import com.nexora.organization.application.command.DisablePositionCommand;
import com.nexora.organization.application.command.UpdatePositionCommand;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.model.Position;
import com.nexora.organization.domain.model.PositionCode;
import com.nexora.organization.domain.model.PositionName;
import com.nexora.organization.domain.repository.PositionRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 岗位写用例（{@code Position} 聚合）。
 *
 * <h2>⚠️ 为什么从 {@link OrganizationCommandService} 拆出来</h2>
 * <p>与 {@link TeamCommandService} 同一原因：原文件同时承载企业 / 团队 / 岗位三个聚合，
 * 补审计后越过 {@code *Service.java ≤ 500 行} 的门禁；那道门禁的意图是「服务要聚焦」，
 * 所以按聚合拆开，而不是把审计压缩成一行骗过门禁。
 *
 * <p>「企业必须可用」仍只有一处实现
 * （{@link OrganizationCommandService#requireActiveOrganization}），本类复用而不复制。
 */
@Service
public class PositionCommandService {

    private final OrganizationCommandService organizationCommandService;
    private final PositionRepository positionRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    /**
     * 构造。
     *
     * @param organizationCommandService 提供「企业必须可用」的唯一实现
     * @param positionRepository         岗位仓储
     * @param eventPublisher             领域事件发布器
     * @param auditPublisher             审计发布器
     */
    public PositionCommandService(
            OrganizationCommandService organizationCommandService,
            PositionRepository positionRepository,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.organizationCommandService = organizationCommandService;
        this.positionRepository = positionRepository;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 创建岗位。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param command        创建命令
     * @param operatorId     操作人
     * @return 新建的岗位
     */
    @Transactional
    public Position createPosition(
            long tenantId,
            long organizationId,
            CreatePositionCommand command,
            String operatorId) {
        organizationCommandService.requireActiveOrganization(tenantId, organizationId);

        PositionCode code = PositionCode.of(command.code());
        if (positionRepository.existsByCode(tenantId, organizationId, code)) {
            throw new NexoraException(
                    OrganizationErrorCode.POSITION_CODE_DUPLICATED,
                    "岗位编码 " + code.value() + " 在该企业内已存在");
        }

        Position position = Position.create(
                tenantId,
                organizationId,
                code,
                PositionName.of(command.name()),
                command.level(),
                command.description(),
                operatorId);
        position = positionRepository.save(position);
        CommandSupport.publish(eventPublisher, position.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.position.create",
                String.valueOf(position.getId()),
                false,
                "创建岗位 " + position.getCode().value());
        return position;
    }

    /**
     * 修改岗位。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param positionId     岗位标识
     * @param command        修改命令
     * @param operatorId     操作人
     * @return 修改后的岗位
     */
    @Transactional
    public Position updatePosition(
            long tenantId,
            long organizationId,
            long positionId,
            UpdatePositionCommand command,
            String operatorId) {
        Position position = requirePosition(tenantId, organizationId, positionId);
        position.update(
                command.name() == null || command.name().isBlank()
                        ? position.getName()
                        : PositionName.of(command.name()),
                command.level() == null ? position.getLevel() : command.level(),
                command.description() == null
                        ? position.getDescription()
                        : command.description(),
                operatorId);
        position = positionRepository.save(position);
        CommandSupport.publish(eventPublisher, position.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.position.update",
                String.valueOf(positionId),
                false,
                "修改岗位 " + position.getCode().value());
        return position;
    }

    /**
     * 停用岗位。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param positionId     岗位标识
     * @param command        停用命令
     * @param operatorId     操作人
     * @return 停用后的岗位
     */
    @Transactional
    public Position disablePosition(
            long tenantId,
            long organizationId,
            long positionId,
            DisablePositionCommand command,
            String operatorId) {
        Position position = requirePosition(tenantId, organizationId, positionId);
        position.disable(command.reason(), operatorId);
        positionRepository.save(position);
        CommandSupport.publish(eventPublisher, position.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.position.disable",
                String.valueOf(positionId),
                true,
                command.reason());
        return position;
    }

    /**
     * 断言岗位存在。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param positionId     岗位标识
     * @return 岗位聚合
     */
    private Position requirePosition(long tenantId, long organizationId, long positionId) {
        return positionRepository
                .findById(tenantId, organizationId, positionId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.POSITION_NOT_FOUND,
                        "岗位不存在，id=" + positionId));
    }
}
