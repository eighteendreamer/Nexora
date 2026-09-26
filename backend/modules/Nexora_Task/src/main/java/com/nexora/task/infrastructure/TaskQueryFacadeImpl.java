package com.nexora.task.infrastructure;

import com.nexora.core.application.FacadeSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.task.api.TaskApiErrorCode;
import com.nexora.task.api.TaskQueryFacade;
import com.nexora.task.api.TaskSnapshot;
import com.nexora.task.api.TaskWorkLogSnapshot;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskQuery;
import com.nexora.task.domain.model.TaskStatus;
import com.nexora.task.domain.model.TaskVisibility;
import com.nexora.task.domain.model.TaskWorkLog;
import com.nexora.task.domain.repository.TaskRepository;
import com.nexora.task.domain.repository.TaskRequirementLinkRepository;
import com.nexora.task.domain.repository.TaskWorkLogRepository;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务查询对外接口实现。
 *
 * <p>放在 {@code infrastructure} 而不是 {@code application}（与 M05 的
 * {@code AuditQueryFacadeImpl}、M06 的 {@code ProjectQueryFacadeImpl}、M07 的
 * {@code RequirementQueryFacadeImpl} 同一取舍）：它是对外契约的适配器，
 * 与 HTTP 控制器同属「输入适配」层，只是调用方从 HTTP 换成了另一个模块。
 *
 * <p><strong>本实现不做权限判定，也不做可见性过滤</strong>——这是
 * {@link TaskQueryFacade} 的类注释已经声明的契约。唯一强制的是<strong>租户隔离</strong>：
 * 租户由调用方显式给出，本类不读 {@code TenantContext}。
 *
 * <p>「不做可见性过滤」在仓储层的表达是 {@link TaskVisibility#unrestricted}：
 * 它生成「不加项目过滤」的 SQL，与 M06 的 {@code ProjectVisibility.all()} 同一形态。
 * <strong>刻意不传 {@code selfEmployeeId}</strong>——那个字段会引入
 * 「我负责的」这个额外分支，而本门面既不认识调用方的用户，也不应该认识。
 *
 * <p><strong>参数防御的方向是「立刻失败」</strong>：{@code tenantId} /
 * {@code taskId} / {@code projectId} / {@code requirementId} 非正数、{@code limit} 非正数、
 * 集合为空，一律抛 {@link TaskApiErrorCode#API_DEPENDENCY_MISSING}。
 *
 * <p><strong>{@code status} 的未知值处理</strong>（契约 §13.1）：调用方通常是按自己的
 * 配置传状态值，M08 新增状态后旧调用方传的值会变成未知——抛错会让「升级 M08」变成
 * 「M09 开始 500」。因此未知值一律返回<strong>空结果</strong>（列表）或 {@code 0}（计数）。
 *
 * <p><strong>已知代价：{@link #workLogsOf} 是 N+1</strong>。工时仓储只提供
 * {@code listByTask}（按任务分页），没有「按项目 + 时间范围」的查询，而本方法
 * 受「不改动持久化层」的约束。因此实现为「先取项目下的任务，再逐个取工时并过滤」。
 * 待仓储补一个按项目 + 日期的查询后应收敛。
 */
@Component("taskQueryFacadeImpl")
public class TaskQueryFacadeImpl implements TaskQueryFacade {

    /**
     * {@link #workLogsOf} 扫描任务数的上限（防止「项目下任务极多」时的一次调用扫全表）。
     */
    private static final int WORK_LOG_TASK_SCAN_LIMIT = 500;

    /** 逐页取任务时的页大小（走仓储的分页上限）。 */
    private static final int TASK_PAGE_SIZE = TaskQuery.MAX_PAGE_SIZE;

    private final TaskRepository taskRepository;
    private final TaskRequirementLinkRepository linkRepository;
    private final TaskWorkLogRepository workLogRepository;
    private final ProjectFacadeAdapter projectAdapter;

    /**
     * 构造门面实现。
     *
     * @param taskRepository   任务仓储
     * @param linkRepository   关联需求仓储（反查需求关联的任务）
     * @param workLogRepository 工时仓储
     * @param projectAdapter   M06 适配器（判定项目是否归档）
     */
    public TaskQueryFacadeImpl(
            TaskRepository taskRepository,
            TaskRequirementLinkRepository linkRepository,
            TaskWorkLogRepository workLogRepository,
            ProjectFacadeAdapter projectAdapter) {
        this.taskRepository = taskRepository;
        this.linkRepository = linkRepository;
        this.workLogRepository = workLogRepository;
        this.projectAdapter = projectAdapter;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TaskSnapshot> findById(long tenantId, long taskId) {
        FacadeSupport.requireNonNegative(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(taskId, "taskId", 本模块错误());
        return taskRepository.findByIdVisible(tenantId, taskId, visibilityAll())
                .map(TaskQueryFacadeImpl::toSnapshot);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TaskSnapshot> findAllByIds(long tenantId, Collection<Long> taskIds) {
        FacadeSupport.requireNonNegative(tenantId, "tenantId", 本模块错误());
        if (taskIds == null || taskIds.isEmpty()) {
            throw missing("taskIds 不能为空");
        }
        for (Long taskId : taskIds) {
            if (taskId == null || taskId <= 0) {
                throw missing("taskIds 含非法标识：" + taskId);
            }
        }
        return taskRepository.findAllByIds(tenantId, taskIds).stream()
                .map(TaskQueryFacadeImpl::toSnapshot)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TaskSnapshot> findByProject(
            long tenantId, long projectId, String status, int limit) {
        FacadeSupport.requireNonNegative(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(projectId, "projectId", 本模块错误());
        FacadeSupport.requirePositive(limit, "limit", 本模块错误());
        List<TaskStatus> statuses = statusesOf(status);
        if (statuses != null && statuses.isEmpty()) {
            // 未知状态：返回空列表而不是抛错（契约 §13.1）
            return List.of();
        }
        return collectInProject(tenantId, projectId, statuses, limit).stream()
                .map(TaskQueryFacadeImpl::toSnapshot)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isTaskWritable(long tenantId, long taskId) {
        FacadeSupport.requireNonNegative(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(taskId, "taskId", 本模块错误());
        Optional<Task> found =
                taskRepository.findByIdVisible(tenantId, taskId, visibilityAll());
        if (found.isEmpty()) {
            // 任务不存在与「存在但不可写」返回同一个值：本方法只回答「能不能写」，
            // 区分二者会把门面变成可以用来枚举 id 空间的存在性探针
            return false;
        }
        Task task = found.get();
        // 用 isReadOnly()（CANCELLED / VERIFIED）而不是 isTerminal()：
        // DONE 虽是终态，但可以 reopen / verify，因此它仍然「可写」。
        // 契约 §13.1 的「状态不是终态」在字面上会误判 DONE。
        if (task.isReadOnly()) {
            return false;
        }
        // 归档状态存在 M06 的表里，本模块不存跨模块快照。
        // 适配器在依赖不可用时 fail-closed（返回 false）：
        // 放行会让归档项目下的内容被改写，而拒绝的代价只是「暂时不能写」
        return projectAdapter.isProjectWritable(tenantId, task.projectId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<TaskSnapshot> findByRequirement(long tenantId, long requirementId, int limit) {
        FacadeSupport.requireNonNegative(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(requirementId, "requirementId", 本模块错误());
        FacadeSupport.requirePositive(limit, "limit", 本模块错误());
        List<Long> taskIds = linkRepository.taskIdsOfRequirement(tenantId, requirementId);
        if (taskIds.isEmpty()) {
            return List.of();
        }
        Set<Long> limited = taskIds.stream().limit(limit).collect(
                java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        return taskRepository.findAllByIds(tenantId, limited).stream()
                .limit(limit)
                .map(TaskQueryFacadeImpl::toSnapshot)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TaskWorkLogSnapshot> workLogsOf(
            long tenantId, long projectId, String fromDate, String toDate, int limit) {
        FacadeSupport.requireNonNegative(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(projectId, "projectId", 本模块错误());
        FacadeSupport.requirePositive(limit, "limit", 本模块错误());
        LocalDate from = parseDate(fromDate, "fromDate");
        LocalDate to = parseDate(toDate, "toDate");
        if (from.isAfter(to)) {
            throw missing("fromDate 不能晚于 toDate：" + fromDate + " > " + toDate);
        }

        List<TaskWorkLogSnapshot> collected = new ArrayList<>();
        for (Task task : collectInProject(tenantId, projectId, null, WORK_LOG_TASK_SCAN_LIMIT)) {
            if (collected.size() >= limit) {
                break;
            }
            collected.addAll(workLogsOfTask(tenantId, task, from, to, limit - collected.size()));
        }
        return collected.stream().limit(limit).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long countByProject(long tenantId, long projectId, String status) {
        FacadeSupport.requireNonNegative(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(projectId, "projectId", 本模块错误());
        TaskStatus single = statusOf(status);
        if (status != null && !status.isBlank() && single == null) {
            // 未知状态：返回 0 而不是抛错（与 findByProject 同一取舍）
            return 0L;
        }
        return taskRepository.countByProject(tenantId, projectId, single);
    }

    // ── 内部 ─────────────────────────────────────────────────────────────

    /**
     * 取项目下的任务（按分页逐页取到 {@code limit} 条）。
     *
     * <p>{@code pageSize} 固定为仓储上限，逐页改变 {@code pageSize} 会让 offset 错位、
     * 从而漏掉或重复记录。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param statuses  状态筛选，可为 {@code null}（不筛选）
     * @param limit     取用上限
     * @return 任务列表
     */
    private List<Task> collectInProject(
            long tenantId, long projectId, List<TaskStatus> statuses, int limit) {
        List<Task> collected = new ArrayList<>();
        int pageNumber = 1;
        while (collected.size() < limit) {
            TaskQuery query = queryOf(projectId, statuses, pageNumber, TASK_PAGE_SIZE);
            PageSlice<Task> slice =
                    taskRepository.listVisible(tenantId, query, visibilityAll());
            if (slice.items().isEmpty()) {
                break;
            }
            collected.addAll(slice.items());
            if (collected.size() >= slice.total()) {
                break;
            }
            pageNumber++;
        }
        return collected.size() > limit ? collected.subList(0, limit) : collected;
    }

    /**
     * 取单个任务在日期范围内的工时（逐页取到 {@code limit} 条）。
     *
     * @param tenantId 租户标识
     * @param task     任务
     * @param from     起始日期（含）
     * @param to       结束日期（含）
     * @param limit    取用上限
     * @return 工时快照列表
     */
    private List<TaskWorkLogSnapshot> workLogsOfTask(
            long tenantId, Task task, LocalDate from, LocalDate to, int limit) {
        List<TaskWorkLogSnapshot> collected = new ArrayList<>();
        int pageNumber = 1;
        while (collected.size() < limit) {
            PageSlice<TaskWorkLog> slice =
                    workLogRepository.listByTask(tenantId, task.id(), pageNumber, TASK_PAGE_SIZE);
            if (slice.items().isEmpty()) {
                break;
            }
            for (TaskWorkLog workLog : slice.items()) {
                LocalDate workDate = workLog.workDate();
                if (workDate != null && !workDate.isBefore(from) && !workDate.isAfter(to)) {
                    collected.add(new TaskWorkLogSnapshot(
                            workLog.id(),
                            workLog.tenantId(),
                            workLog.taskId(),
                            task.projectId(),
                            workLog.employeeId(),
                            workLog.workDate().toString(),
                            workLog.hours().value(),
                            workLog.note()));
                    if (collected.size() >= limit) {
                        break;
                    }
                }
            }
            if (collected.size() >= slice.total() || pageNumber * TASK_PAGE_SIZE >= slice.total()) {
                break;
            }
            pageNumber++;
        }
        return collected;
    }

    /**
     * 构造项目内的查询条件。
     *
     * @param projectId  项目标识
     * @param statuses   状态筛选，可为 {@code null}（不筛选）
     * @param pageNumber 页码
     * @param pageSize   每页条数
     * @return 查询条件
     */
    private static TaskQuery queryOf(
            long projectId, List<TaskStatus> statuses, int pageNumber, int pageSize) {
        return new TaskQuery(
                statuses == null ? List.of() : statuses,
                List.of(),
                List.of(),
                null,
                null,
                projectId,
                null,
                null,
                null,
                null,
                false,
                pageNumber,
                pageSize);
    }

    /**
     * 解析状态筛选。
     *
     * <p>返回值的三种含义必须能区分：{@code null} = 不筛选；空列表 = 传了未知状态
     * （调用方应返回空结果）；非空列表 = 按这些状态筛选。
     *
     * @param status 状态字符串，可为 {@code null} / 空白
     * @return 状态列表；入参为空白时返回 {@code null}
     */
    private static List<TaskStatus> statusesOf(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        TaskStatus single = statusOf(status);
        return single == null ? List.of() : List.of(single);
    }

    /**
     * 解析单个状态值。
     *
     * @param status 状态字符串，可为 {@code null} / 空白
     * @return 状态；入参为空白或未知值时返回 {@code null}
     */
    private static TaskStatus statusOf(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return TaskStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /**
     * 解析 ISO-8601 日期。
     *
     * @param value 日期字符串
     * @param name  参数名（错误信息里用）
     * @return 日期
     * @throws NexoraException 入参为空或格式非法
     */
    private static LocalDate parseDate(String value, String name) {
        if (value == null || value.isBlank()) {
            throw missing(name + " 不能为空");
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException ex) {
            throw missing(name + " 必须是 ISO-8601 日期：" + value);
        }
    }

    /**
     * 不过滤的可见性条件。
     *
     * <p>见类注释：门面刻意不做数据范围过滤，因此这里恒为「不受限」。
     *
     * @return 可见性条件
     */
    private static TaskVisibility visibilityAll() {
        return TaskVisibility.unrestricted(null);
    }

    /**
     * 把任务聚合转成对外快照。
     *
     * <p>只映射 {@link TaskSnapshot} 声明的字段：正文、自定义字段、取消 / 重开理由、
     * 物化路径与深度都<strong>刻意不带</strong>（理由见该记录的类注释）。
     *
     * @param task 任务聚合
     * @return 快照
     */
    private static TaskSnapshot toSnapshot(Task task) {
        return new TaskSnapshot(
                task.id(),
                task.tenantId(),
                task.projectId(),
                task.code().value(),
                task.title().value(),
                task.status().name(),
                task.taskType().name(),
                task.parentId(),
                task.assigneeEmployeeId(),
                task.cycleId(),
                TaskSnapshot.iso(task.dueDate()),
                TaskSnapshot.iso(task.createdAt()),
                TaskSnapshot.iso(task.updatedAt()));
    }

    /**
     * 本模块的错误工厂，供 {@link FacadeSupport} 的参数校验回调使用。
     *
     * <p>把「怎么造异常」交给调用模块自己决定，{@code FacadeSupport} 只负责
     * 「什么算非法值」这一条规则——避免每个门面各抄一份校验逻辑。
     *
     * @return 错误工厂
     */
    private static FacadeSupport.NexoraErrorFactory 本模块错误() {
        return TaskQueryFacadeImpl::missing;
    }

    /**
     * 构造「缺少必要参数」异常。
     *
     * @param detail 明细
     * @return 异常
     */
    private static NexoraException missing(String detail) {
        return new NexoraException(TaskApiErrorCode.API_DEPENDENCY_MISSING, detail);
    }
}
