package com.nexora.project.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.application.command.SaveProjectCycleCommand;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.event.ProjectCycleStatusChangedEvent;
import com.nexora.project.domain.model.CycleStatus;
import com.nexora.project.domain.model.DateRange;
import com.nexora.project.domain.model.ProjectCycle;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.repository.ProjectCycleRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目迭代写用例（新建 / 更新 / 激活 / 关闭 / 删除）。
 *
 * <p>对应 {@code 04-api-contract.md} §4，权限 {@code project:cycle:manage} +
 * 项目角色 {@code ≥ MEMBER}。
 *
 * <p><strong>三处刻意的「不做」</strong>：
 *
 * <table border="1">
 *   <caption>契约明确的不做</caption>
 *   <tr><th>不做</th><th>理由</th></tr>
 *   <tr><td>关闭迭代时<strong>不搬运未完成任务</strong></td>
 *       <td>需要读 M08 的数据（依赖方向禁止）、需要猜测「哪个是下一个迭代」，
 *           且是一次<strong>不可见的批量数据变更</strong>——一次点击改了上百条任务，
 *           用户很难察觉与回滚（决策 D27）</td></tr>
 *   <tr><td>不强制迭代时间不重叠</td>
 *       <td>真实团队会并行多个时间盒（如「冲刺」与「维护窗口」）。
 *           「禁止重叠」是产品偏好而非领域规则（决策 D26）</td></tr>
 *   <tr><td>不检查 M08 是否引用了被删的迭代</td>
 *       <td>依赖方向禁止。M08 应订阅 {@code ProjectCycleStatusChangedEvent} 并自行告警</td></tr>
 * </table>
 *
 * <p><strong>「同一项目同时只有一个 {@code ACTIVE} 迭代」不靠本类保证</strong>：
 * 应用层「先查后写」在并发下会漏（两个请求同时查到「当前 0 个 ACTIVE」，
 * 于是各自激活一个）。库层的部分唯一索引 {@code uk_project_cycle_active} 是唯一可靠手段，
 * 本类的预检查只是为了让错误码更友好。
 */
@Service
public class ProjectCycleCommandService {

    /** 审计资源类型。 */
    private static final String RESOURCE_TYPE = "project";

    /** 关闭迭代时给用户看的提示。 */
    private static final String UNFINISHED_HINT =
            "该迭代下可能仍有未完成项。任务搬运请在任务模块中处理。";

    private final ProjectAccessGuard guard;
    private final ProjectCycleRepository cycleRepository;
    private final AuditEventPublisher auditPublisher;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 构造服务。
     *
     * @param guard           项目访问守卫
     * @param cycleRepository 迭代仓储
     * @param auditPublisher  审计发布器
     * @param eventPublisher  领域事件发布器
     */
    public ProjectCycleCommandService(
            ProjectAccessGuard guard,
            ProjectCycleRepository cycleRepository,
            AuditEventPublisher auditPublisher,
            ApplicationEventPublisher eventPublisher) {
        this.guard = guard;
        this.cycleRepository = cycleRepository;
        this.auditPublisher = auditPublisher;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 新建迭代（{@code PLANNED}）。
     *
     * @param projectId 项目标识
     * @param command   保存命令
     * @return 新迭代标识
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 日期非法
     */
    @Transactional
    public long create(long projectId, SaveProjectCycleCommand command) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        long tenantId = tenantId();
        String operator = guard.operator();
        ProjectCycle cycle = ProjectCycle.plan(
                tenantId,
                projectId,
                command.name(),
                command.goal(),
                new DateRange(command.startDate(), command.endDate()),
                operator);
        ProjectCycle saved = cycleRepository.save(cycle);
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.cycle.save",
                String.valueOf(saved.id()), false,
                "projectId=" + projectId + ", name=" + saved.name()
                        + ", asRole=" + access.auditRole());
        return saved.id();
    }

    /**
     * 更新迭代（名称 / 目标 / 时间盒）。
     *
     * <p>{@code COMPLETED} 的迭代不可修改：已关闭的时间盒是历史事实，
     * 改它会让「关闭时的目标是什么」无从追溯。
     *
     * @param projectId 项目标识
     * @param cycleId   迭代标识
     * @param command   保存命令
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 迭代不存在 / 已关闭
     */
    @Transactional
    public void update(long projectId, long cycleId, SaveProjectCycleCommand command) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        ProjectCycle cycle = requireCycle(projectId, cycleId);
        ProjectCycle updated = cycle.updateBasicInfo(
                command.name(),
                command.goal(),
                new DateRange(command.startDate(), command.endDate()),
                guard.operator());
        cycleRepository.save(updated);
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.cycle.save",
                String.valueOf(cycleId), false,
                "projectId=" + projectId + ", name=" + updated.name()
                        + ", asRole=" + access.auditRole());
    }

    /**
     * 激活迭代（{@code PLANNED → ACTIVE}）。
     *
     * @param projectId 项目标识
     * @param cycleId   迭代标识
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 迭代不存在 / 状态不允许 / 已有进行中迭代
     */
    @Transactional
    public void activate(long projectId, long cycleId) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        ProjectCycle cycle = requireCycle(projectId, cycleId);
        if (cycleRepository.findActive(tenantId(), projectId).isPresent()) {
            // 库层 uk_project_cycle_active 是最终保证；这里先拦一次是为了给出可读的错误码
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_CYCLE_STATE_INVALID,
                    "该项目已有进行中的迭代，不能同时激活第二个");
        }
        ProjectCycle activated = cycle.activate(guard.operator());
        cycleRepository.save(activated);
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.cycle.save",
                String.valueOf(cycleId), false,
                "projectId=" + projectId + ", action=ACTIVATE, asRole=" + access.auditRole());
        publishStatus(projectId, cycleId, CycleStatus.ACTIVE);
    }

    /**
     * 关闭迭代（{@code ACTIVE → COMPLETED}）。
     *
     * @param projectId 项目标识
     * @param cycleId   迭代标识
     * @return 未完成项提示（纯文本，不是数据——M06 不知道有多少未完成项，那在 M08）
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 迭代不存在 / 状态不允许
     */
    @Transactional
    public String close(long projectId, long cycleId) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        ProjectCycle cycle = requireCycle(projectId, cycleId);
        ProjectCycle closed = cycle.complete(guard.operator());
        cycleRepository.save(closed);
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.cycle.close",
                String.valueOf(cycleId), false,
                "projectId=" + projectId + ", name=" + closed.name()
                        + ", asRole=" + access.auditRole());
        publishStatus(projectId, cycleId, CycleStatus.COMPLETED);
        return UNFINISHED_HINT;
    }

    /**
     * 删除迭代（<strong>只允许删 {@code PLANNED}</strong>）。
     *
     * <p>删掉已完成的迭代会丢失「那段时间做了什么」——那是历史事实，
     * 而迭代是它的唯一载体。
     *
     * @param projectId 项目标识
     * @param cycleId   迭代标识
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 迭代不存在 / 状态不允许
     */
    @Transactional
    public void delete(long projectId, long cycleId) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        ProjectCycle cycle = requireCycle(projectId, cycleId);
        if (cycle.status() != CycleStatus.PLANNED) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_CYCLE_STATE_INVALID,
                    "只允许删除尚未开始的迭代，当前状态：" + cycle.status());
        }
        cycleRepository.delete(tenantId(), projectId, cycleId);
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.cycle.delete",
                String.valueOf(cycleId), false,
                "projectId=" + projectId + ", name=" + cycle.name()
                        + ", asRole=" + access.auditRole());
    }

    /**
     * 按标识取迭代。
     *
     * @param projectId 项目标识
     * @param cycleId   迭代标识
     * @return 迭代
     * @throws NexoraException 迭代不存在或不属于该项目
     */
    private ProjectCycle requireCycle(long projectId, long cycleId) {
        return cycleRepository.findById(tenantId(), projectId, cycleId)
                .orElseThrow(() -> new NexoraException(
                        ProjectErrorCode.PROJECT_CYCLE_NOT_FOUND, "迭代不存在：" + cycleId));
    }

    /**
     * 发布迭代状态变更事件。
     *
     * @param projectId 项目标识
     * @param cycleId   迭代标识
     * @param status    变更后的状态
     */
    private void publishStatus(long projectId, long cycleId, CycleStatus status) {
        CommandSupport.publish(
                eventPublisher,
                List.of(new ProjectCycleStatusChangedEvent(
                        tenantId(), projectId, cycleId, status.name(), Instant.now())));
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
