package com.nexora.project.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.application.command.SaveProjectMilestoneCommand;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.event.ProjectMilestoneCompletedEvent;
import com.nexora.project.domain.model.ProjectMilestone;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.repository.ProjectMilestoneRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目里程碑写用例（新建 / 更新 / 完成 / 重开 / 删除）。
 *
 * <p>对应 {@code 04-api-contract.md} §5，权限 {@code project:milestone:manage} +
 * 项目角色 {@code ≥ MEMBER}。
 *
 * <p><strong>{@code complete} 与 {@code reopen} 是一对</strong>：
 * 里程碑<strong>允许回退</strong>（{@code OPEN ⇄ COMPLETED}）。允许回退是刻意的——
 * 里程碑常被「提前庆祝」后又发现没做完，禁止回退会让人<strong>不敢点完成</strong>，
 * 那比「点了又撤回」更糟。
 *
 * <p><strong>只在完成时发事件，不在重开时发</strong>：重开是「纠正误操作」，
 * 而完成是「一个目标节点达成了」——后者才值得通知。若将来 M08 需要感知重开，
 * 应新增一个事件而不是给现有事件加 {@code action} 字段（那会让订阅方必须处理两种语义）。
 *
 * <p><strong>删除里程碑允许</strong>：它不承载业务数据（任务挂在迭代上，不在里程碑上），
 * 删掉不会产生孤儿。这一点与迭代不同（迭代的删除被限制为 {@code PLANNED}）。
 */
@Service
public class ProjectMilestoneCommandService {

    /** 审计资源类型。 */
    private static final String RESOURCE_TYPE = "project";

    private final ProjectAccessGuard guard;
    private final ProjectMilestoneRepository milestoneRepository;
    private final AuditEventPublisher auditPublisher;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 构造服务。
     *
     * @param guard               项目访问守卫
     * @param milestoneRepository 里程碑仓储
     * @param auditPublisher      审计发布器
     * @param eventPublisher      领域事件发布器
     */
    public ProjectMilestoneCommandService(
            ProjectAccessGuard guard,
            ProjectMilestoneRepository milestoneRepository,
            AuditEventPublisher auditPublisher,
            ApplicationEventPublisher eventPublisher) {
        this.guard = guard;
        this.milestoneRepository = milestoneRepository;
        this.auditPublisher = auditPublisher;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 新建里程碑（{@code OPEN}）。
     *
     * @param projectId 项目标识
     * @param command   保存命令
     * @return 新里程碑标识
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 参数非法
     */
    @Transactional
    public long create(long projectId, SaveProjectMilestoneCommand command) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        ProjectMilestone milestone = ProjectMilestone.create(
                tenantId(),
                projectId,
                command.name(),
                command.description(),
                command.targetDate(),
                sortOrderOf(command),
                guard.operator());
        ProjectMilestone saved = milestoneRepository.save(milestone);
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.milestone.save",
                String.valueOf(saved.id()), false,
                "projectId=" + projectId + ", name=" + saved.name()
                        + ", asRole=" + access.auditRole());
        return saved.id();
    }

    /**
     * 更新里程碑（名称 / 描述 / 目标日期 / 排序）。
     *
     * @param projectId   项目标识
     * @param milestoneId 里程碑标识
     * @param command     保存命令
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 里程碑不存在 / 参数非法
     */
    @Transactional
    public void update(long projectId, long milestoneId, SaveProjectMilestoneCommand command) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        ProjectMilestone milestone = requireMilestone(projectId, milestoneId);
        ProjectMilestone updated = milestone.updateBasicInfo(
                command.name(),
                command.description(),
                command.targetDate(),
                command.sortOrder() == null ? milestone.sortOrder() : command.sortOrder(),
                guard.operator());
        milestoneRepository.save(updated);
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.milestone.save",
                String.valueOf(milestoneId), false,
                "projectId=" + projectId + ", name=" + updated.name()
                        + ", asRole=" + access.auditRole());
    }

    /**
     * 完成里程碑。
     *
     * @param projectId   项目标识
     * @param milestoneId 里程碑标识
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 里程碑不存在 / 已完成
     */
    @Transactional
    public void complete(long projectId, long milestoneId) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        ProjectMilestone milestone = requireMilestone(projectId, milestoneId);
        milestoneRepository.save(milestone.complete(guard.operator()));
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.milestone.complete",
                String.valueOf(milestoneId), false,
                "projectId=" + projectId + ", name=" + milestone.name()
                        + ", asRole=" + access.auditRole());
        CommandSupport.publish(
                eventPublisher,
                List.of(new ProjectMilestoneCompletedEvent(
                        tenantId(), projectId, milestoneId, Instant.now())));
    }

    /**
     * 重开里程碑（{@code COMPLETED → OPEN}，允许回退）。
     *
     * @param projectId   项目标识
     * @param milestoneId 里程碑标识
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 里程碑不存在 / 未完成
     */
    @Transactional
    public void reopen(long projectId, long milestoneId) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        ProjectMilestone milestone = requireMilestone(projectId, milestoneId);
        milestoneRepository.save(milestone.reopen(guard.operator()));
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.milestone.save",
                String.valueOf(milestoneId), false,
                "projectId=" + projectId + ", action=REOPEN, name=" + milestone.name()
                        + ", asRole=" + access.auditRole());
    }

    /**
     * 删除里程碑。
     *
     * @param projectId   项目标识
     * @param milestoneId 里程碑标识
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 里程碑不存在
     */
    @Transactional
    public void delete(long projectId, long milestoneId) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        ProjectMilestone milestone = requireMilestone(projectId, milestoneId);
        milestoneRepository.delete(tenantId(), projectId, milestoneId);
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.milestone.delete",
                String.valueOf(milestoneId), false,
                "projectId=" + projectId + ", name=" + milestone.name()
                        + ", asRole=" + access.auditRole());
    }

    /**
     * 按标识取里程碑。
     *
     * @param projectId   项目标识
     * @param milestoneId 里程碑标识
     * @return 里程碑
     * @throws NexoraException 里程碑不存在或不属于该项目
     */
    private ProjectMilestone requireMilestone(long projectId, long milestoneId) {
        return milestoneRepository.findById(tenantId(), projectId, milestoneId)
                .orElseThrow(() -> new NexoraException(
                        ProjectErrorCode.PROJECT_MILESTONE_NOT_FOUND,
                        "里程碑不存在：" + milestoneId));
    }

    /**
     * 取排序序号，缺省为 0。
     *
     * @param command 保存命令
     * @return 排序序号
     */
    private int sortOrderOf(SaveProjectMilestoneCommand command) {
        return command.sortOrder() == null ? 0 : command.sortOrder();
    }

    /**
     * 当前租户标识。
     *
     * @return 租户标识
     */
    private long tenantId() {
        return guard.tenantId();
    }
}
