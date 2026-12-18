package com.nexora.task.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.Degradation;
import com.nexora.project.api.ProjectCycleSnapshot;
import com.nexora.task.application.query.TaskBoardView;
import com.nexora.task.application.query.TaskCycleView;
import com.nexora.task.application.query.TaskSummaryView;
import com.nexora.task.application.query.TaskProjectOverviewView;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskQuery;
import com.nexora.task.domain.model.TaskStatus;
import com.nexora.task.domain.model.TaskType;
import com.nexora.task.domain.model.TaskVisibility;
import com.nexora.task.domain.repository.TaskLabelRepository;
import com.nexora.task.domain.repository.TaskRepository;
import com.nexora.task.domain.repository.TaskWorkLogRepository;
import com.nexora.task.infrastructure.ProjectFacadeAdapter;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务列表与看板读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §3.2 / §5。详情在
 * {@link TaskDetailQueryService}，树在 {@link TaskHierarchyQueryService}，
 * 评论在 {@link TaskCommentQueryService}，变更记录在 {@link TaskChangeLogQueryService}。
 *
 * <p><strong>可见性一律走 {@link TaskAccessGuard} 与仓储的
 * {@code findByIdVisible} / {@code listVisible}</strong>，本类<strong>不自己写任何
 * 过滤逻辑</strong>：过滤条件进 SQL 而不是在 Java 里 {@code if (!visible)}——
 * 后者会让分页的 {@code total} 与条目数不一致（{@code total} 会是全量），
 * 并在两次调用之间产生「项目被转走」的窗口。
 *
 * <p><strong>列表不返回 {@code allowedActions}</strong>：动作清单是单条资源的概念
 * （{@code 05-permission-matrix.md} §6.6），放进列表会让每行都带上一个集合，
 * 而列表页也不渲染动作按钮。它只在详情里返回。
 *
 * <p><strong>降级分两条路，语义不同</strong>（契约 §1.7）：
 *
 * <table border="1">
 *   <caption>两条降级路径</caption>
 *   <tr><th>入口</th><th>M06 不可用时</th><th>理由</th></tr>
 *   <tr><td>任务池列表（{@code GET /api/v1/tasks}）</td>
 *       <td><strong>空列表</strong> + {@code degradations}</td>
 *       <td>跨项目列表本来就可能是空集，「拿不到可见范围 → 什么都看不见」
 *           是一个合法的结果，且降级方向指向「看得少」</td></tr>
 *   <tr><td>详情 / 项目内列表</td>
 *       <td><strong>抛 503</strong></td>
 *       <td>单条读取无法「降级为空」——那会把「依赖挂了」伪装成「这条任务不存在」；
 *           项目内列表的项目已由 URL 指定，返回空列表会让前端把
 *           「这个项目不归你」读成「这个项目还没有任务」</td></tr>
 * </table>
 */
@Service
public class TaskQueryService {

    private final TaskAccessGuard guard;
    private final TaskRepository taskRepository;
    private final TaskWorkLogRepository workLogRepository;
    private final TaskLabelRepository labelRepository;
    private final ProjectFacadeAdapter projectAdapter;

    /**
     * 构造服务。
     *
     * @param guard             任务访问守卫
     * @param taskRepository    任务仓储
     * @param workLogRepository 工时仓储（列表行的实际工时）
     * @param labelRepository   标签关联仓储（列表行的 labelIds）
     * @param projectAdapter    M06 适配器（可见性、迭代、降级）
     */
    public TaskQueryService(
            TaskAccessGuard guard,
            TaskRepository taskRepository,
            TaskWorkLogRepository workLogRepository,
            TaskLabelRepository labelRepository,
            ProjectFacadeAdapter projectAdapter) {
        this.guard = guard;
        this.taskRepository = taskRepository;
        this.workLogRepository = workLogRepository;
        this.labelRepository = labelRepository;
        this.projectAdapter = projectAdapter;
    }

    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * @return 降级记录
     */
    public List<Degradation> degradations() {
        return guard.degradations();
    }

    /**
     * 任务池列表（跨项目）。
     *
     * <p>对应契约 §3.2。可见性走 M06 的三分支；可见项目被截断（{@code truncated}）时
     * <strong>额外</strong>追加一条降级记录——它表达的是「范围被收窄」而不是「模块挂了」。
     *
     * @param statuses           状态筛选（单个），可为 {@code null}
     * @param types              类型筛选（单个），可为 {@code null}
     * @param assigneeEmployeeId 负责人筛选，可为 {@code null}
     * @param reporterEmployeeId 报告人筛选，可为 {@code null}
     * @param projectId          项目筛选，可为 {@code null}
     * @param dueBefore          到期日上界，可为 {@code null}
     * @param pageNumber         页码，从 1 开始
     * @param pageSize           每页条数（上限 100）
     * @return 任务分页
     * @throws NexoraException 分页参数越界（400）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    @Transactional(readOnly = true)
    public PageSlice<TaskSummaryView> list(
            List<TaskStatus> statuses,
            List<TaskType> types,
            Long assigneeEmployeeId,
            Long reporterEmployeeId,
            Long projectId,
            LocalDate dueBefore,
            int pageNumber,
            int pageSize) {
        return list(
                statuses, types, assigneeEmployeeId, reporterEmployeeId,
                projectId, null, dueBefore, pageNumber, pageSize);
    }

    /**
     * 任务池列表（跨项目，支持按标题关键字搜索）。
     *
     * @param statuses           状态筛选（单个），可为 {@code null}
     * @param types              类型筛选（单个），可为 {@code null}
     * @param assigneeEmployeeId 负责人筛选，可为 {@code null}
     * @param reporterEmployeeId 报告人筛选，可为 {@code null}
     * @param projectId          项目筛选，可为 {@code null}
     * @param keyword            标题关键字（大小写不敏感），可为 {@code null}
     * @param dueBefore          到期日上界，可为 {@code null}
     * @param pageNumber         页码，从 1 开始
     * @param pageSize           每页条数（上限 100）
     * @return 任务分页
     * @throws NexoraException 分页参数越界（400）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    @Transactional(readOnly = true)
    public PageSlice<TaskSummaryView> list(
            List<TaskStatus> statuses,
            List<TaskType> types,
            Long assigneeEmployeeId,
            Long reporterEmployeeId,
            Long projectId,
            String keyword,
            LocalDate dueBefore,
            int pageNumber,
            int pageSize) {
        return list(
                statuses, types, assigneeEmployeeId, reporterEmployeeId,
                projectId, null, keyword, dueBefore, pageNumber, pageSize);
    }

    /**
     * 任务池列表（跨项目，支持按关联需求与标题关键字搜索）。
     *
     * @param statuses           状态筛选（单个），可为 {@code null}
     * @param types              类型筛选（单个），可为 {@code null}
     * @param assigneeEmployeeId 负责人筛选，可为 {@code null}
     * @param reporterEmployeeId 报告人筛选，可为 {@code null}
     * @param projectId          项目筛选，可为 {@code null}
     * @param requirementId      关联需求筛选，可为 {@code null}
     * @param keyword            标题关键字（大小写不敏感），可为 {@code null}
     * @param dueBefore          到期日上界，可为 {@code null}
     * @param pageNumber         页码，从 1 开始
     * @param pageSize           每页条数（上限 100）
     * @return 任务分页
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    @Transactional(readOnly = true)
    public PageSlice<TaskSummaryView> list(
            List<TaskStatus> statuses,
            List<TaskType> types,
            Long assigneeEmployeeId,
            Long reporterEmployeeId,
            Long projectId,
            Long requirementId,
            String keyword,
            LocalDate dueBefore,
            int pageNumber,
            int pageSize) {
        long tenantId = guard.tenantId();
        TaskQuery query = new TaskQuery(
                statuses, types, List.of(), assigneeEmployeeId, reporterEmployeeId,
                projectId, null, normalizeKeyword(keyword), dueBefore, null, false,
                pageNumber, pageSize, requirementId);
        if (!projectAdapter.available()) {
            // 读降级：拿不到可见范围时返回空列表（方向指向「看得少」），
            // 而不是抛 503——跨项目列表「空」是一个合法结果，且契约 §1.7 明确
            // 把它登记为一条降级路径
            return new PageSlice<>(List.of(), 0L, pageNumber, pageSize);
        }
        // ⚠️ 用 listVisibility() 而不是 visibility()：可见项目被截断时它会记一条降级
        //    （`truncatedDegradation()` 在 2026-10-31 之前零调用方，前端提示条永远不出现）
        return page(tenantId, query, guard.listVisibility());
    }

    /**
     * 项目内任务列表（本模块最热路径）。
     *
     * <p>对应契约 §5.1。与任务池列表的关键差异：项目已由 URL 指定，可见性
     * <strong>一次判定</strong>且<strong>永不降级</strong>——不可见一律 404
     * {@code TASK_PROJECT_NOT_FOUND}。
     *
     * @param projectId          项目标识
     * @param statuses           状态筛选（单个），可为 {@code null}
     * @param types              类型筛选（单个），可为 {@code null}
     * @param assigneeEmployeeId 负责人筛选，可为 {@code null}
     * @param cycleId            迭代筛选，可为 {@code null}
     * @param pageNumber         页码，从 1 开始
     * @param pageSize           每页条数（上限 100）
     * @return 任务分页
     * @throws NexoraException 项目模块不可用（503）／项目不存在或不可见（404）／分页参数越界（400）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    @Transactional(readOnly = true)
    public PageSlice<TaskSummaryView> projectTasks(
            long projectId,
            List<TaskStatus> statuses,
            List<TaskType> types,
            Long assigneeEmployeeId,
            Long cycleId,
            int pageNumber,
            int pageSize) {
        return projectTasks(
                projectId, statuses, types, assigneeEmployeeId, cycleId,
                null, pageNumber, pageSize);
    }

    /**
     * 项目内任务列表（支持按标题关键字搜索）。
     *
     * @param projectId          项目标识
     * @param statuses           状态筛选（单个），可为 {@code null}
     * @param types              类型筛选（单个），可为 {@code null}
     * @param assigneeEmployeeId 负责人筛选，可为 {@code null}
     * @param cycleId            迭代筛选，可为 {@code null}
     * @param keyword            标题关键字（大小写不敏感），可为 {@code null}
     * @param pageNumber         页码，从 1 开始
     * @param pageSize           每页条数（上限 100）
     * @return 任务分页
     * @throws NexoraException 项目模块不可用（503）／项目不存在或不可见（404）／分页参数越界（400）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    @Transactional(readOnly = true)
    public PageSlice<TaskSummaryView> projectTasks(
            long projectId,
            List<TaskStatus> statuses,
            List<TaskType> types,
            Long assigneeEmployeeId,
            Long cycleId,
            String keyword,
            int pageNumber,
            int pageSize) {
        guard.requireProjectReadable(projectId);
        TaskQuery query = new TaskQuery(
                statuses, types, List.of(), assigneeEmployeeId, null,
                projectId, cycleId, normalizeKeyword(keyword), null, null, false,
                pageNumber, pageSize);
        return page(guard.tenantId(), query, guard.visibility());
    }

    /** 项目任务概览（不受分页影响）。 */
    @Transactional(readOnly = true)
    public TaskProjectOverviewView projectOverview(long projectId) {
        guard.requireProjectReadable(projectId);
        TaskRepository.TaskOverviewRows rows = taskRepository.overviewByProject(
                guard.tenantId(), projectId);
        BigDecimal rate = rows.total() == 0
                ? BigDecimal.ZERO
                : BigDecimal.valueOf(rows.completed())
                        .divide(BigDecimal.valueOf(rows.total()), 4, java.math.RoundingMode.HALF_UP);
        List<TaskProjectOverviewView.AssigneeView> assignees = rows.assignees().stream()
                .map(row -> new TaskProjectOverviewView.AssigneeView(
                        row.employeeId(),
                        row.employeeId() == null ? "未分配" : "员工 #" + row.employeeId(),
                        row.total(), row.completed(), row.overdue()))
                .toList();
        return new TaskProjectOverviewView(
                rows.total(), rows.completed(), rate, rows.overdue(), assignees);
    }

    /**
     * 缺陷列表（{@code GET /api/v1/projects/{projectId}/issues}）。
     *
     * <p>对应契约 §5.2。它是<strong>任务列表 + {@code taskType} 的语义别名</strong>：
     * 请求体 / 响应体与 {@link #projectTasks} 逐字相同，只是<strong>强制</strong>加上
     * 「{@code taskType} 属于 {@code isIssue()} 的四个类型」这个条件。
     *
     * <p>为什么给一个语义别名而不是让前端传四个 {@code taskType}：
     * ① 前端传四个值会让查询变成 {@code IN (...)} 而不是等值（索引利用率略降）；
     * ② 更重要的是<strong>「Issue 是什么」这个定义只有一个地方</strong>（后端），
     * 前端不需要知道「哪四个类型算 Issue」。
     *
     * @param projectId          项目标识
     * @param type               在四类里再筛一类，可为 {@code null}
     * @param statuses           状态筛选（单个），可为 {@code null}
     * @param assigneeEmployeeId 负责人筛选，可为 {@code null}
     * @param pageNumber         页码，从 1 开始
     * @param pageSize           每页条数（上限 100）
     * @return 任务分页
     * @throws NexoraException 项目模块不可用（503）／项目不存在或不可见（404）／分页参数越界（400）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    @Transactional(readOnly = true)
    public PageSlice<TaskSummaryView> issues(
            long projectId,
            TaskType type,
            List<TaskStatus> statuses,
            Long assigneeEmployeeId,
            int pageNumber,
            int pageSize) {
        return issues(projectId, type, statuses, assigneeEmployeeId, null, pageNumber, pageSize);
    }

    /**
     * 缺陷列表（支持按标题关键字搜索）。
     *
     * @param projectId          项目标识
     * @param type               在四类里再筛一类，可为 {@code null}
     * @param statuses           状态筛选（单个），可为 {@code null}
     * @param assigneeEmployeeId 负责人筛选，可为 {@code null}
     * @param keyword            标题关键字（大小写不敏感），可为 {@code null}
     * @param pageNumber         页码，从 1 开始
     * @param pageSize           每页条数（上限 100）
     * @return 任务分页
     * @throws NexoraException 项目模块不可用（503）／项目不存在或不可见（404）／分页参数越界（400）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    @Transactional(readOnly = true)
    public PageSlice<TaskSummaryView> issues(
            long projectId,
            TaskType type,
            List<TaskStatus> statuses,
            Long assigneeEmployeeId,
            String keyword,
            int pageNumber,
            int pageSize) {
        guard.requireProjectReadable(projectId);
        List<TaskType> types = issueTypes(type);
        TaskQuery query = new TaskQuery(
                statuses, types, List.of(), assigneeEmployeeId, null,
                projectId, null, normalizeKeyword(keyword), null, null, false,
                pageNumber, pageSize);
        return page(guard.tenantId(), query, guard.visibility());
    }

    /**
     * 看板视图（{@code GET /api/v1/projects/{projectId}/tasks/board}）。
     *
     * <p>对应契约 §5.4。<strong>返回扁平列表</strong>，列由前端按 {@code status} 分组。
     * {@code cycle} 字段来自 M06 的 {@code cyclesOf}，<strong>不在 M08 的表里</strong>。
     *
     * @param projectId          项目标识
     * @param cycleId            迭代筛选，可为 {@code null}
     * @param assigneeEmployeeId 负责人泳道筛选，可为 {@code null}
     * @param pageNumber         页码，从 1 开始
     * @param pageSize           每页条数（上限 100）
     * @return 看板读模型
     * @throws NexoraException 项目模块不可用（503）／项目不存在或不可见（404）／分页参数越界（400）
     */
    @Transactional(readOnly = true)
    public TaskBoardView board(
            long projectId,
            Long cycleId,
            Long assigneeEmployeeId,
            int pageNumber,
            int pageSize) {
        PageSlice<TaskSummaryView> slice =
                projectTasks(projectId, null, null, assigneeEmployeeId, cycleId,
                        pageNumber, pageSize);
        TaskCycleView cycle = cycleView(guard.tenantId(), projectId, cycleId);
        return new TaskBoardView(
                slice.items(), slice.total(), slice.pageNumber(), slice.pageSize(), cycle);
    }

    // ── 内部 ─────────────────────────────────────────────────────────────

    /**
     * 执行一次可见性分页查询并补齐展示字段。
     *
     * @param tenantId   租户标识
     * @param query      查询条件
     * @param visibility 可见性条件
     * @return 任务分页
     */
    private PageSlice<TaskSummaryView> page(
            long tenantId, TaskQuery query, TaskVisibility visibility) {
        PageSlice<Task> slice = taskRepository.listVisible(tenantId, query, visibility);
        List<Task> items = slice.items();
        if (items.isEmpty()) {
            return new PageSlice<>(List.of(), slice.total(), slice.pageNumber(), slice.pageSize());
        }
        List<TaskSummaryView> views = new ArrayList<>(items.size());
        for (Task task : items) {
            views.add(new TaskSummaryView(
                    task.id(),
                    task.code().value(),
                    task.projectId(),
                    task.title().value(),
                    task.taskType().name(),
                    task.status().name(),
                    task.priority() == null ? null : task.priority().code(),
                    task.assigneeEmployeeId(),
                    task.dueDate(),
                    task.estimatedHours(),
                    workLogRepository.sumByTask(tenantId, task.id()),
                    labelRepository.labelIdsOf(tenantId, task.id()),
                    task.cycleId(),
                    task.updatedAt(),
                    task.severity(),
                    task.resolution(),
                    task.storyPoints()));
        }
        return new PageSlice<>(views, slice.total(), slice.pageNumber(), slice.pageSize());
    }

    /**
     * 解析看板的迭代信息。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param cycleId   迭代标识，可为 {@code null}
     * @return 迭代视图；未筛选或解析不到时为 {@code null}
     */
    private TaskCycleView cycleView(long tenantId, long projectId, Long cycleId) {
        if (cycleId == null) {
            return null;
        }
        for (ProjectCycleSnapshot snapshot : projectAdapter.cyclesOf(tenantId, projectId)) {
            if (snapshot.id() == cycleId) {
                return new TaskCycleView(
                        snapshot.id(), snapshot.name(), snapshot.status(),
                        snapshot.startDate(), snapshot.endDate());
            }
        }
        return null;
    }

    /**
     * 缺陷类型清单（{@code isIssue()} 的四个类型，可选再收窄一个）。
     *
     * @param type 指定类型，可为 {@code null}
     * @return 类型清单
     */
    private static List<TaskType> issueTypes(TaskType type) {
        if (type != null && type.isIssue()) {
            return List.of(type);
        }
        List<TaskType> types = new ArrayList<>();
        for (TaskType candidate : TaskType.values()) {
            if (candidate.isIssue()) {
                types.add(candidate);
            }
        }
        return types;
    }

    private static String normalizeKeyword(String keyword) {
        if (keyword == null) {
            return null;
        }
        String trimmed = keyword.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
