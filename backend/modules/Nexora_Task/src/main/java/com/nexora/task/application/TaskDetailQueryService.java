package com.nexora.task.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.project.api.ProjectLabelSnapshot;
import com.nexora.requirement.api.RequirementSnapshot;
import com.nexora.task.application.query.TaskDetailView;
import com.nexora.task.application.query.TaskLabelView;
import com.nexora.task.application.query.TaskRequirementView;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskActor;
import com.nexora.task.domain.repository.TaskAttachmentRepository;
import com.nexora.task.domain.repository.TaskCommentRepository;
import com.nexora.task.domain.repository.TaskLabelRepository;
import com.nexora.task.domain.repository.TaskRepository;
import com.nexora.task.domain.repository.TaskRequirementLinkRepository;
import com.nexora.task.domain.repository.TaskWorkLogRepository;
import com.nexora.task.domain.service.TaskStatusPolicy;
import com.nexora.task.infrastructure.ProjectFacadeAdapter;
import com.nexora.task.infrastructure.RequirementFacadeAdapter;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务详情读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §3.3。列表与看板在 {@link TaskQueryService}。
 *
 * <p><strong>读接口不要项目角色</strong>：可见性已经由 M06 的数据范围决定，
 * 再要求 {@code ≥ VIEWER} 会产生「列表里看得见、点进去 403」——自相矛盾。
 * 因此本类只调 {@code requireVisibleTask}，不调 {@code requireWritableTask}。
 *
 * <p>几个字段的来源必须固定：
 *
 * <table border="1">
 *   <caption>字段来源</caption>
 *   <tr><th>字段</th><th>来源</th><th>不可用时</th></tr>
 *   <tr><td>{@code labels}</td><td>M06</td>
 *       <td>空列表 + 降级记录；解析不到的项标 {@code deleted}</td></tr>
 *   <tr><td>{@code requirements}</td><td>M07</td>
 *       <td>空列表 + 降级记录</td></tr>
 *   <tr><td>{@code allowedActions}</td><td>{@link TaskStatusPolicy}</td>
 *       <td>永不可为空——它不依赖任何外部模块</td></tr>
 *   <tr><td>{@code governor} / {@code myRole} / {@code projectWritable}</td>
 *       <td>M06</td><td>M06 不可用则整体 503</td></tr>
 * </table>
 *
 * <p><strong>{@code allowedActions} 只由状态机决定，不含权限点</strong>
 * （{@code 05-permission-matrix.md} §6.6：{@code allowedActions} 不是权限判定）：
 * 权限点不足由 M03 的拦截器在入口直接 403，把权限点混进动作清单会让
 * 「同一个状态在不同角色下返回不同的动作集合」，而前端无法解释这个差异。
 * 它与 M07 的做法逐字一致。
 */
@Service
public class TaskDetailQueryService {

    private final TaskAccessGuard guard;
    private final TaskRepository taskRepository;
    private final TaskCommentRepository commentRepository;
    private final TaskAttachmentRepository attachmentRepository;
    private final TaskWorkLogRepository workLogRepository;
    private final TaskLabelRepository labelRepository;
    private final TaskRequirementLinkRepository requirementLinkRepository;
    private final TaskStatusPolicy statusPolicy;
    private final ProjectFacadeAdapter projectAdapter;
    private final RequirementFacadeAdapter requirementAdapter;

    /**
     * 构造服务。
     *
     * @param guard                     任务访问守卫
     * @param taskRepository            任务仓储
     * @param commentRepository         评论仓储（详情页的评论数来自它的分页 total）
     * @param attachmentRepository      附件仓储（详情页的附件数）
     * @param workLogRepository         工时仓储（详情页的实际工时）
     * @param labelRepository           标签关联仓储（详情的 labelIds）
     * @param requirementLinkRepository 需求关联仓储（详情的关联需求）
     * @param statusPolicy              状态策略（{@code allowedActions} 唯一来源）
     * @param projectAdapter            M06 适配器（项目名、可见性、标签、降级）
     * @param requirementAdapter        M07 适配器（关联需求解析）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public TaskDetailQueryService(
            TaskAccessGuard guard,
            TaskRepository taskRepository,
            TaskCommentRepository commentRepository,
            TaskAttachmentRepository attachmentRepository,
            TaskWorkLogRepository workLogRepository,
            TaskLabelRepository labelRepository,
            TaskRequirementLinkRepository requirementLinkRepository,
            TaskStatusPolicy statusPolicy,
            ProjectFacadeAdapter projectAdapter,
            RequirementFacadeAdapter requirementAdapter) {
        this.guard = guard;
        this.taskRepository = taskRepository;
        this.commentRepository = commentRepository;
        this.attachmentRepository = attachmentRepository;
        this.workLogRepository = workLogRepository;
        this.labelRepository = labelRepository;
        this.requirementLinkRepository = requirementLinkRepository;
        this.statusPolicy = statusPolicy;
        this.projectAdapter = projectAdapter;
        this.requirementAdapter = requirementAdapter;
    }

    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * <p>⚠️ <strong>2026-10-28 补</strong>：本类此前<strong>没有</strong>这个出口，
     * 于是详情接口<strong>从不</strong>返回 {@code degradations}——而契约 §1.7 的
     * 第 2 / 3 条明确要求「详情接口 {@code myRole} = null + 降级」
     * 「详情返回空标签列表 + 降级」。降级在适配器里被记录、
     * 却<strong>没有通道送到响应</strong>：前端看到空标签区，
     * 无从区分「这个任务没有标签」与「项目模块挂了」。
     *
     * <p>它与 {@code TaskQueryService#degradations()} 同一形状，只是数据源是
     * {@link TaskAccessGuard}——详情的降级（角色 / 标签 / 负责人 / 自定义字段）
     * 都经由守卫汇总的四个适配器记录。
     *
     * @return 降级记录
     */
    public List<Degradation> degradations() {
        return guard.degradations();
    }

    /**
     * 任务详情。
     *
     * @param taskId 任务标识
     * @return 详情读模型
     * @throws NexoraException 项目模块不可用（503）／任务不存在或不可见（404）
     */
    @Transactional(readOnly = true)
    public TaskDetailView detail(long taskId) {
        long tenantId = guard.tenantId();
        Task task = guard.requireVisibleTask(taskId);
        TaskActor actor = guard.actorOf(task);

        return new TaskDetailView(
                task.id(),
                task.tenantId(),
                task.projectId(),
                task.code().value(),
                task.title().value(),
                task.description(),
                task.taskType().name(),
                task.status().name(),
                task.priority() == null ? null : task.priority().code(),
                task.parentId(),
                task.path().value(),
                task.depth(),
                task.assigneeEmployeeId(),
                task.reporterEmployeeId(),
                task.cycleId(),
                task.dueDate(),
                task.estimatedHours(),
                actualHours(tenantId, task.id()),
                task.completedAt(),
                task.cancelledAt(),
                task.cancelledReason(),
                task.reopenedAt(),
                task.reopenReason(),
                task.verifiedAt(),
                task.verifiedByEmployeeId(),
                task.version(),
                task.createdAt(),
                task.createdBy(),
                task.updatedAt(),
                task.updatedBy(),
                allowedActions(task),
                actor.governor(),
                actor.projectRole().name(),
                projectAdapter.isProjectWritable(tenantId, task.projectId()),
                assigneeActive(tenantId, task),
                labelsOf(tenantId, task),
                requirementsOf(tenantId, task),
                taskRepository.countChildren(tenantId, task.id()),
                commentRepository.listByTask(tenantId, task.id(), 1, 1).total(),
                attachmentRepository.countByTask(tenantId, task.id()),
                task.severity(),
                task.resolution(),
                task.environment(),
                task.reproductionSteps(),
                task.storyPoints());
    }

    // ── 内部 ─────────────────────────────────────────────────────────────

    /**
     * 详情页的允许动作清单（稳定顺序）。
     *
     * @param task 任务
     * @return 动作名列表
     */
    private List<String> allowedActions(Task task) {
        return statusPolicy.allowedActions(task.status(), task.taskType()).stream()
                .sorted(Comparator.naturalOrder())
                .toList();
    }

    /**
     * 实际工时（派生值，来自工时求和）。
     *
     * @param tenantId 租户标识
     * @param taskId   任务标识
     * @return 工时合计；无记录时为 {@code null}
     */
    private BigDecimal actualHours(long tenantId, long taskId) {
        return workLogRepository.sumByTask(tenantId, taskId);
    }

    /**
     * 负责人是否仍是项目的 ACTIVE 成员。
     *
     * <p>无负责人时返回 {@code true}：它不是「已不在项目内」，
     * 前端不该显示「负责人已不在项目内」。
     *
     * @param tenantId 租户标识
     * @param task     任务
     * @return 在职成员返回 {@code true}
     */
    private boolean assigneeActive(long tenantId, Task task) {
        if (task.assigneeEmployeeId() == null) {
            return true;
        }
        // ⚠️ 用读路径的 findMembersQuietly（不是写路径的 requireMembersOf）：
        //    详情页为一个布尔值让整页 503 不划算，契约 §1.7 要求读接口降级。
        //    ⚠️ 读不到成员时返回 true（**不**断言「负责人已不在项目内」）：
        //    那句警告是一句事实陈述，没有证据就不能说——与「403 vs 503」同一条判据。
        return projectAdapter.findMembersQuietly(tenantId, task.projectId())
                .map(members -> members.stream()
                        .anyMatch(member -> member.employeeId() == task.assigneeEmployeeId()))
                .orElse(true);
    }

    /**
     * 解析任务的标签（含「已删除」占位）。
     *
     * @param tenantId 租户标识
     * @param task     任务
     * @return 标签列表
     */
    private List<TaskLabelView> labelsOf(long tenantId, Task task) {
        List<Long> labelIds = labelRepository.labelIdsOf(tenantId, task.id());
        if (labelIds.isEmpty()) {
            return List.of();
        }
        // ⚠️ 读不到项目标签时返回空列表，**不**把每个标签都标成「已删除」：
        //    后者是一句凭空的断言（标签还在 M06 里，只是这次没读到）。
        //    契约 §1.7 第 3 条要求「详情返回空标签列表 + 降级」，不是「全部已删除」。
        Optional<List<ProjectLabelSnapshot>> snapshots =
                projectAdapter.findLabelsQuietly(tenantId, task.projectId());
        if (snapshots.isEmpty()) {
            return List.of();
        }
        Map<Long, ProjectLabelSnapshot> byId = new LinkedHashMap<>();
        for (ProjectLabelSnapshot snapshot : snapshots.get()) {
            byId.put(snapshot.id(), snapshot);
        }
        List<TaskLabelView> views = new ArrayList<>(labelIds.size());
        for (Long labelId : labelIds) {
            ProjectLabelSnapshot snapshot = byId.get(labelId);
            views.add(snapshot == null
                    ? TaskLabelView.deleted(labelId)
                    : new TaskLabelView(
                            snapshot.id(), snapshot.code(), snapshot.name(), snapshot.color(),
                            false));
        }
        return views;
    }

    /**
     * 解析任务的关联需求。
     *
     * @param tenantId 租户标识
     * @param task     任务
     * @return 关联需求列表
     */
    private List<TaskRequirementView> requirementsOf(long tenantId, Task task) {
        List<Long> requirementIds = requirementLinkRepository.requirementIdsOf(tenantId, task.id());
        if (requirementIds.isEmpty()) {
            return List.of();
        }
        Map<Long, RequirementSnapshot> byId =
                requirementAdapter.findAllByIdsQuietly(tenantId, requirementIds);
        List<TaskRequirementView> views = new ArrayList<>(requirementIds.size());
        for (Long requirementId : requirementIds) {
            RequirementSnapshot snapshot = byId.get(requirementId);
            if (snapshot == null) {
                continue;
            }
            views.add(new TaskRequirementView(
                    snapshot.id(),
                    snapshot.code(),
                    snapshot.title(),
                    snapshot.status(),
                    snapshot.requirementType(),
                    snapshot.projectId()));
        }
        return views;
    }
}
