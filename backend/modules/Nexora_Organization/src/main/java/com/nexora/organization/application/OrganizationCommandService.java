package com.nexora.organization.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.application.command.ChangeOrganizationStatusCommand;
import com.nexora.organization.application.command.CreateOrganizationCommand;
import com.nexora.organization.application.command.CreatePositionCommand;
import com.nexora.organization.application.command.CreateTeamCommand;
import com.nexora.organization.application.command.DisablePositionCommand;
import com.nexora.organization.application.command.DisableTeamCommand;
import com.nexora.organization.application.command.UpdateOrganizationCommand;
import com.nexora.organization.application.command.UpdatePositionCommand;
import com.nexora.organization.application.command.UpdateTeamCommand;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.model.Organization;
import com.nexora.organization.domain.model.OrganizationCode;
import com.nexora.organization.domain.model.OrganizationName;
import com.nexora.organization.domain.model.Position;
import com.nexora.organization.domain.model.PositionCode;
import com.nexora.organization.domain.model.PositionName;
import com.nexora.organization.domain.model.Team;
import com.nexora.organization.domain.model.TeamCode;
import com.nexora.organization.domain.model.TeamName;
import com.nexora.organization.domain.repository.OrganizationRepository;
import com.nexora.organization.domain.repository.PositionRepository;
import com.nexora.organization.domain.repository.TeamRepository;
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
 * <strong>聚合边界</strong>——部门、员工、归属关系、邀请各自成类，
 * 而非按代码行数随机切割。
 */
@Service
public class OrganizationCommandService {

    private static final Logger log = LoggerFactory.getLogger(OrganizationCommandService.class);

    private final OrganizationRepository organizationRepository;
    private final TeamRepository teamRepository;
    private final PositionRepository positionRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    public OrganizationCommandService(
            OrganizationRepository organizationRepository,
            TeamRepository teamRepository,
            PositionRepository positionRepository,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.organizationRepository = organizationRepository;
        this.teamRepository = teamRepository;
        this.positionRepository = positionRepository;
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

        organizationRepository.save(organization);
        CommandSupport.publish(eventPublisher, organization.pullDomainEvents());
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

    // ------------------------------------------------------------ 团队

    /**
     * 创建团队。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param command        创建命令
     * @param operatorId     操作人
     * @return 新建的团队
     */
    @Transactional
    public Team createTeam(
            long tenantId, long organizationId, CreateTeamCommand command, String operatorId) {
        requireActiveOrganization(tenantId, organizationId);

        TeamCode code = TeamCode.of(command.code());
        if (teamRepository.existsByCode(tenantId, organizationId, code)) {
            throw new NexoraException(
                    OrganizationErrorCode.TEAM_CODE_DUPLICATED,
                    "团队编码 " + code.value() + " 在该企业内已存在");
        }

        Team team = Team.create(
                tenantId,
                organizationId,
                code,
                TeamName.of(command.name()),
                command.description(),
                operatorId);
        teamRepository.save(team);
        CommandSupport.publish(eventPublisher, team.pullDomainEvents());
        return team;
    }

    /**
     * 修改团队名称与描述。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param teamId         团队标识
     * @param command        修改命令
     * @param operatorId     操作人
     * @return 修改后的团队
     */
    @Transactional
    public Team updateTeam(
            long tenantId,
            long organizationId,
            long teamId,
            UpdateTeamCommand command,
            String operatorId) {
        Team team = requireTeam(tenantId, organizationId, teamId);
        team.update(
                command.name() == null || command.name().isBlank()
                        ? team.getName()
                        : TeamName.of(command.name()),
                command.description() == null ? team.getDescription() : command.description(),
                operatorId);
        teamRepository.save(team);
        CommandSupport.publish(eventPublisher, team.pullDomainEvents());
        return team;
    }

    /**
     * 停用团队。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param teamId         团队标识
     * @param command        停用命令
     * @param operatorId     操作人
     * @return 停用后的团队
     */
    @Transactional
    public Team disableTeam(
            long tenantId,
            long organizationId,
            long teamId,
            DisableTeamCommand command,
            String operatorId) {
        Team team = requireTeam(tenantId, organizationId, teamId);
        team.disable(command.reason(), operatorId);
        teamRepository.save(team);
        CommandSupport.publish(eventPublisher, team.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.team.disable",
                String.valueOf(teamId),
                true,
                command.reason());
        return team;
    }

    // ------------------------------------------------------------ 岗位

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
        requireActiveOrganization(tenantId, organizationId);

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
        positionRepository.save(position);
        CommandSupport.publish(eventPublisher, position.pullDomainEvents());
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
        positionRepository.save(position);
        CommandSupport.publish(eventPublisher, position.pullDomainEvents());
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

    /**
     * 断言团队存在。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param teamId         团队标识
     * @return 团队聚合
     */
    Team requireTeam(long tenantId, long organizationId, long teamId) {
        return teamRepository
                .findById(tenantId, organizationId, teamId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.TEAM_NOT_FOUND, "团队不存在，id=" + teamId));
    }

    /**
     * 断言岗位存在。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param positionId     岗位标识
     * @return 岗位聚合
     */
    Position requirePosition(long tenantId, long organizationId, long positionId) {
        return positionRepository
                .findById(tenantId, organizationId, positionId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.POSITION_NOT_FOUND,
                        "岗位不存在，id=" + positionId));
    }
}
