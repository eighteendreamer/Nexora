package com.nexora.organization.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.organization.application.command.CreateTeamCommand;
import com.nexora.organization.application.command.DisableTeamCommand;
import com.nexora.organization.application.command.UpdateTeamCommand;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.model.Team;
import com.nexora.organization.domain.model.TeamCode;
import com.nexora.organization.domain.model.TeamName;
import com.nexora.organization.domain.repository.TeamRepository;
import com.nexora.core.common.exception.NexoraException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 团队写用例（{@code Team} 聚合）。
 *
 * <h2>⚠️ 为什么从 {@link OrganizationCommandService} 拆出来</h2>
 * <p>原文件同时承载「企业 / 团队 / 岗位」三个聚合的写用例，补审计后越过
 * {@code *Service.java ≤ 500 行} 的门禁。那道门禁的意图就是「服务要聚焦」——
 * 用压缩格式绕过它等于把门禁变成摆设，所以按聚合拆开。
 *
 * <p>⚠️ 拆分的判据是<b>聚合边界</b>，不是行数：团队/岗位各有自己的仓储、编码唯一性规则
 * 与状态机，与企业的「停用后不可新增下级」只是<b>调用关系</b>，不是同一条规则。
 * 「企业必须可用」这一条仍只有一处实现（{@link OrganizationCommandService#requireActiveOrganization}），
 * 本类与 {@link EmployeeCommandService} 一样复用它，不复制判断。
 */
@Service
public class TeamCommandService {

    private final OrganizationCommandService organizationCommandService;
    private final TeamRepository teamRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    /**
     * 构造。
     *
     * @param organizationCommandService 提供「企业必须可用」的唯一实现
     * @param teamRepository             团队仓储
     * @param eventPublisher             领域事件发布器
     * @param auditPublisher             审计发布器
     */
    public TeamCommandService(
            OrganizationCommandService organizationCommandService,
            TeamRepository teamRepository,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.organizationCommandService = organizationCommandService;
        this.teamRepository = teamRepository;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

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
        organizationCommandService.requireActiveOrganization(tenantId, organizationId);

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
        team = teamRepository.save(team);
        CommandSupport.publish(eventPublisher, team.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.team.create",
                String.valueOf(team.getId()),
                false,
                "创建团队 " + team.getCode().value());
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
        team = teamRepository.save(team);
        CommandSupport.publish(eventPublisher, team.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.team.update",
                String.valueOf(teamId),
                false,
                "修改团队 " + team.getCode().value());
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

    /**
     * 断言团队存在。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param teamId         团队标识
     * @return 团队聚合
     */
    private Team requireTeam(long tenantId, long organizationId, long teamId) {
        return teamRepository
                .findById(tenantId, organizationId, teamId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.TEAM_NOT_FOUND,
                        "团队不存在，id=" + teamId));
    }
}
