package com.nexora.task.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.task.application.command.AssignTaskCommand;
import com.nexora.task.application.command.ChangeTaskTypeCommand;
import com.nexora.task.application.command.CreateTaskCommand;
import com.nexora.task.application.command.UpdateTaskCommand;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.event.TaskAssignedEvent;
import com.nexora.task.domain.event.TaskCreatedEvent;
import com.nexora.task.domain.model.ProjectRole;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskCode;
import com.nexora.task.domain.model.TaskEditor;
import com.nexora.task.domain.model.TaskMutation;
import com.nexora.task.domain.model.TaskPriority;
import com.nexora.task.domain.model.TaskTitle;
import com.nexora.task.domain.model.TaskType;
import com.nexora.task.domain.repository.TaskRepository;
import com.nexora.task.domain.service.TaskCodePolicy;
import com.nexora.task.infrastructure.OrganizationFacadeAdapter;
import com.nexora.task.infrastructure.ProjectFacadeAdapter;
import com.nexora.task.infrastructure.SystemFacadeAdapter;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务写用例：创建 / 更新基本信息 / 改类型 / 分配负责人。
 *
 * <p>对应 {@code 04-api-contract.md} §3.1 / §3.4 / §3.5 / §3.6。移动（改父）在
 * {@link TaskHierarchyCommandService}，状态流转在 {@link TaskTransitionService}。
 *
 * <p><strong>跨聚合前置条件在本类、调用聚合之前完成</strong>（契约 §6.2 的判定顺序）：
 * 「父任务存在且同项目 / 负责人是项目成员 / 迭代属于项目 / 优先级在字典中」都需要
 * 跨聚合或跨模块数据，全部在调用 {@code Task.create} / {@code updateBasicInfo}
 * <strong>之前</strong>校验。聚合自身只校验单行内可判定的不变式。
 *
 * <p><strong>为什么「改类型」与「分配」各有一个方法而不是并入 update</strong>：
 * 它们各有独立的权限点语义（改类型高危、分配不是）、独立的审计动作
 * （{@code task.type.change} / {@code task.assign}）与独立的二次确认要求。
 * 并入 {@code update} 会让「高危」这个属性丢失——而 {@code PATCH} 是低频审计的。
 */
@Service
public class TaskCommandService {

    private final TaskAccessGuard guard;
    private final TaskRepository taskRepository;
    private final TaskWriteSupport writeSupport;
    private final TaskCodePolicy codePolicy;
    private final ProjectFacadeAdapter projectAdapter;
    private final OrganizationFacadeAdapter organizationAdapter;
    private final SystemFacadeAdapter systemAdapter;

    /**
     * 构造服务。
     *
     * @param guard               任务访问守卫
     * @param taskRepository      任务仓储
     * @param writeSupport        写用例公共动作
     * @param codePolicy          编码生成策略
     * @param projectAdapter      M06 适配器（项目可写 / 父任务可见 / 成员 / 迭代）
     * @param organizationAdapter M02 适配器（报告人在职校验）
     * @param systemAdapter       M04 适配器（优先级字典）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public TaskCommandService(
            TaskAccessGuard guard,
            TaskRepository taskRepository,
            TaskWriteSupport writeSupport,
            TaskCodePolicy codePolicy,
            ProjectFacadeAdapter projectAdapter,
            OrganizationFacadeAdapter organizationAdapter,
            SystemFacadeAdapter systemAdapter) {
        this.guard = guard;
        this.taskRepository = taskRepository;
        this.writeSupport = writeSupport;
        this.codePolicy = codePolicy;
        this.projectAdapter = projectAdapter;
        this.organizationAdapter = organizationAdapter;
        this.systemAdapter = systemAdapter;
    }

    /**
     * 创建任务。
     *
     * <p>对应契约 §3.1。返回新任务的标识；控制器随后调
     * {@code TaskQueryService.detail} 返回完整详情（含 {@code allowedActions} 与
     * {@code governor}）——创建成功后前端通常原地跳转详情页，
     * 返回完整详情可以省掉一次可能不一致的详情请求。
     *
     * @param command 创建命令
     * @return 新任务标识
     * @throws NexoraException 项目不可用 / 不可见（503/404）／已归档（409）／角色不足（403）／
     *                         参数非法（400）
     */
    @Transactional
    public long create(CreateTaskCommand command) {
        long tenantId = TenantContext.requireBusinessId(guard.tenantId());
        guard.requireProjectCreatable(command.projectId());
        systemAdapter.requirePriorityInDictionary(tenantId, command.priority());

        TaskType taskType = parseTypeOrDefault(command.taskType());
        Long parentId = command.parentId();
        int depth = 0;
        if (parentId != null) {
            Task parent = requireVisibleParent(tenantId, parentId);
            depth = parent.depth() + 1;
        }
        projectAdapter.requireProjectMember(tenantId, command.projectId(),
                command.assigneeEmployeeId());
        projectAdapter.requireCycleInProject(tenantId, command.projectId(), command.cycleId());
        if (command.reporterEmployeeId() != null) {
            organizationAdapter.requireActiveEmployee(tenantId, command.reporterEmployeeId());
        }

        TaskCode code = codePolicy.next(tenantId);
        Task task = Task.create(
                tenantId,
                command.projectId(),
                code,
                new TaskTitle(command.title()),
                command.description(),
                taskType,
                priorityOf(command.priority()),
                parentId,
                depth,
                command.assigneeEmployeeId(),
                command.reporterEmployeeId(),
                command.cycleId(),
                command.dueDate(),
                command.estimatedHours(),
                command.severity(),
                command.resolution(),
                command.environment(),
                command.reproductionSteps(),
                command.storyPoints(),
                guard.operator(),
                guard.currentEmployeeId().orElse(null));

        Task saved = taskRepository.insert(task);
        writeSupport.audit(saved.id(), "task.create", false,
                "asRole=" + roleNameOf(saved.projectId()) + "; taskType=" + saved.taskType().name());
        writeSupport.publish(List.of(new TaskCreatedEvent(
                tenantId,
                saved.id(),
                saved.projectId(),
                saved.taskType().name(),
                saved.code().value(),
                saved.reporterEmployeeId(),
                Instant.now())));
        return saved.id();
    }

    /**
     * 更新任务基本信息（{@code PATCH} 语义）。
     *
     * <p>对应契约 §3.4。未提供的字段不修改；变更集为空时不写变更记录（幂等）。
     *
     * @param taskId  任务标识
     * @param command 更新命令
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         版本缺失或冲突（400/409）／参数非法（400）
     */
    @Transactional
    public void update(long taskId, UpdateTaskCommand command) {
        long tenantId = guard.tenantId();
        TaskAccessGuard.TaskAccess access = guard.requireWritableTask(taskId, ProjectRole.MEMBER);
        Task task = access.task();
        writeSupport.requireVersion(task, command.version());
        systemAdapter.requirePriorityInDictionary(tenantId, command.priority());
        projectAdapter.requireCycleInProject(tenantId, task.projectId(), command.cycleId());

        TaskEditor editor = new TaskEditor(
                command.presentFields(),
                command.title(),
                command.description(),
                command.priority(),
                null,
                null,
                command.cycleId(),
                command.dueDate(),
                command.estimatedHours(),
                command.severity(),
                command.resolution(),
                command.environment(),
                command.reproductionSteps(),
                command.storyPoints());
        TaskMutation mutation = task.updateBasicInfo(editor, guard.operator(), Instant.now());
        writeSupport.persist(access, mutation, command.version(), writeSupport.updatedEvent(mutation));
        writeSupport.audit(taskId, "task.update", false, detailOf(access, mutation));
    }

    /**
     * 变更任务类型（<strong>高危</strong>，需二次确认）。
     *
     * <p>对应契约 §3.5。仅当 {@code status = TODO} 时可改，否则
     * {@code TASK_TYPE_CHANGE_NOT_ALLOWED}（409）。
     *
     * @param taskId  任务标识
     * @param command 改类型命令
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         未二次确认（428）／类型不允许变更（409）／版本冲突（409）
     */
    @Transactional
    public void changeType(long taskId, ChangeTaskTypeCommand command) {
        CommandSupport.requireConfirmed(command.confirmed(), "变更任务类型");
        TaskAccessGuard.TaskAccess access = guard.requireWritableTask(taskId, ProjectRole.MEMBER);
        Task task = access.task();
        writeSupport.requireVersion(task, command.version());

        TaskType target = parseType(command.taskType());
        Set<String> present = new LinkedHashSet<>();
        present.add(TaskEditor.FIELD_TASK_TYPE);
        TaskEditor editor = new TaskEditor(
                present, null, null, null, target, null, null, null, null);
        TaskMutation mutation = task.updateBasicInfo(editor, guard.operator(), Instant.now());
        writeSupport.persist(access, mutation, command.version(), writeSupport.updatedEvent(mutation));
        writeSupport.audit(taskId, "task.type.change", true,
                "asRole=" + access.auditRole() + "; taskType=" + target.name());
    }

    /**
     * 分配 / 变更负责人。
     *
     * <p>对应契约 §3.6。{@code assigneeEmployeeId} 为 {@code null} = 取消分配。
     * 负责人必须是项目的 ACTIVE 成员，否则 {@code TASK_ASSIGNEE_NOT_PROJECT_MEMBER}。
     *
     * @param taskId  任务标识
     * @param command 分配命令
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         负责人不是项目成员（400）／版本冲突（409）
     */
    @Transactional
    public void assign(long taskId, AssignTaskCommand command) {
        TaskAccessGuard.TaskAccess access = guard.requireWritableTask(taskId, ProjectRole.MEMBER);
        Task task = access.task();
        writeSupport.requireVersion(task, command.version());
        projectAdapter.requireProjectMember(
                guard.tenantId(), task.projectId(), command.assigneeEmployeeId());

        Long previous = task.assigneeEmployeeId();
        Set<String> present = new LinkedHashSet<>();
        present.add(TaskEditor.FIELD_ASSIGNEE_EMPLOYEE_ID);
        TaskEditor editor = new TaskEditor(
                present, null, null, null, null, command.assigneeEmployeeId(), null, null, null);
        TaskMutation mutation = task.updateBasicInfo(editor, guard.operator(), Instant.now());
        writeSupport.persist(access, mutation, command.version(), List.of(new TaskAssignedEvent(
                guard.tenantId(),
                task.id(),
                task.projectId(),
                command.assigneeEmployeeId(),
                previous,
                Instant.now())));
        writeSupport.audit(taskId, "task.assign", false,
                "asRole=" + access.auditRole()
                        + "; assigneeEmployeeId=" + command.assigneeEmployeeId());
    }

    // ── 内部 ─────────────────────────────────────────────────────────────

    /**
     * 加载父任务（必须可见且同项目）。
     *
     * @param tenantId 租户标识
     * @param parentId 父任务标识
     * @return 父任务
     * @throws NexoraException 父任务不存在或不可见（404）
     */
    private Task requireVisibleParent(long tenantId, long parentId) {
        return taskRepository.findByIdVisible(tenantId, parentId, guard.visibility())
                .orElseThrow(() -> new NexoraException(
                        TaskErrorCode.TASK_PARENT_NOT_FOUND,
                        "父任务不存在或无权访问：" + parentId));
    }

    /**
     * 解析任务类型（非法值抛 400）。
     *
     * @param value 类型字符串
     * @return 类型
     * @throws NexoraException 类型非法
     */
    private static TaskType parseType(String value) {
        if (value == null || value.isBlank()) {
            throw new NexoraException(TaskErrorCode.TASK_TYPE_INVALID, "任务类型不能为空");
        }
        try {
            return TaskType.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(
                    TaskErrorCode.TASK_TYPE_INVALID, "任务类型不合法：" + value);
        }
    }

    /**
     * 解析任务类型，未提供时默认 {@code TASK}。
     *
     * @param value 类型字符串，可为 {@code null} / 空白
     * @return 类型
     * @throws NexoraException 类型非法
     */
    private static TaskType parseTypeOrDefault(String value) {
        return value == null || value.isBlank() ? TaskType.TASK : parseType(value);
    }

    /**
     * 构造优先级值对象。
     *
     * @param value 优先级 code，可为 {@code null} / 空白
     * @return 值对象；未提供时为 {@code null}
     */
    private static TaskPriority priorityOf(String value) {
        return value == null || value.isBlank() ? null : new TaskPriority(value.trim());
    }

    /**
     * 解析当前用户在项目内的角色名（审计明细用）。
     *
     * @param projectId 项目标识
     * @return 角色名
     */
    private String roleNameOf(long projectId) {
        return guard.actorOfProject(projectId).auditRoleName();
    }

    /**
     * 构造审计明细（<strong>不含敏感值</strong>）。
     *
     * @param access   访问上下文
     * @param mutation 变更结果
     * @return 明细
     */
    private static String detailOf(
            TaskAccessGuard.TaskAccess access, TaskMutation mutation) {
        return "asRole=" + access.auditRole()
                + "; changedFields=" + mutation.changeSet().changes().stream()
                        .map(com.nexora.task.domain.model.ChangeSet.FieldChange::fieldName)
                        .toList();
    }
}
