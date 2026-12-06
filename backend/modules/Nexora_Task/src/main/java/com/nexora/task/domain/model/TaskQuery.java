package com.nexora.task.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import java.time.LocalDate;
import java.util.List;

/**
 * 任务列表查询条件（同时承载<strong>过滤条件与分页</strong>）。
 *
 * <p><strong>为什么分页与过滤在同一个对象里</strong>：仓储的 {@code listVisible}
 * 必须让计数与列表使用<strong>同一组条件</strong>，否则分页的 {@code total}
 * 与实际条目数会不一致。把条件与分页放在一起，两者就不可能用错
 * （与 M07 的 {@code RequirementQuery} 同一取舍）。
 *
 * <p><strong>可见性不在这里</strong>：它由 {@link TaskVisibility} 单独承载，
 * 作为仓储方法的<strong>必经参数</strong>——让「忘了带可见性」在编译期失败。
 *
 * <p>排序由后端固定为 {@code updated_at DESC}，<strong>不接受客户端传排序字段</strong>：
 * 排序字段会直接进 SQL，是可注入面；且任务列表的排序语义（最近活跃优先）
 * 是产品决定，不是用户偏好。
 *
 * @param statuses         状态筛选（空表示不过滤）
 * @param types            类型筛选（空表示不过滤）
 * @param priorities       优先级筛选（空表示不过滤）
 * @param assigneeEmployeeId 负责人筛选，可为 {@code null}
 * @param reporterEmployeeId 报告人筛选，可为 {@code null}
 * @param projectId        项目筛选，可为 {@code null}（非空时等价于「项目内列表」）
 * @param cycleId          迭代筛选，可为 {@code null}
 * @param keyword          标题关键字（{@code ILIKE '%kw%'}），可为 {@code null}
 * @param dueBefore        截止日期上界（含），可为 {@code null}
 * @param dueAfter         截止日期下界（含），可为 {@code null}
 * @param mine             {@code true} 时只返回「我负责的 + 我提的」
 * @param pageNumber       页码，从 1 开始
 * @param pageSize         每页条数
 * @param requirementId    关联需求筛选，可为 {@code null}
 */
public record TaskQuery(
        List<TaskStatus> statuses,
        List<TaskType> types,
        List<String> priorities,
        Long assigneeEmployeeId,
        Long reporterEmployeeId,
        Long projectId,
        Long cycleId,
        String keyword,
        LocalDate dueBefore,
        LocalDate dueAfter,
        boolean mine,
        int pageNumber,
        int pageSize,
        Long requirementId) {

    /**
     * 兼容旧构造器（不含关联需求筛选）。
     *
     * @param statuses           状态筛选
     * @param types              类型筛选
     * @param priorities         优先级筛选
     * @param assigneeEmployeeId 负责人筛选
     * @param reporterEmployeeId 报告人筛选
     * @param projectId          项目筛选
     * @param cycleId            迭代筛选
     * @param keyword            关键字
     * @param dueBefore          截止日期上界
     * @param dueAfter           截止日期下界
     * @param mine               只看与我相关
     * @param pageNumber         页码
     * @param pageSize           每页条数
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public TaskQuery(
            List<TaskStatus> statuses,
            List<TaskType> types,
            List<String> priorities,
            Long assigneeEmployeeId,
            Long reporterEmployeeId,
            Long projectId,
            Long cycleId,
            String keyword,
            LocalDate dueBefore,
            LocalDate dueAfter,
            boolean mine,
            int pageNumber,
            int pageSize) {
        this(statuses, types, priorities, assigneeEmployeeId, reporterEmployeeId,
                projectId, cycleId, keyword, dueBefore, dueAfter, mine, pageNumber, pageSize, null);
    }

    /** 默认每页条数。 */
    public static final int DEFAULT_PAGE_SIZE = 20;

    /** 每页条数上限（配置项 {@code nexora.task.list.max-page-size}）。 */
    public static final int MAX_PAGE_SIZE = 100;

    /**
     * 构造查询条件并校验分页参数。
     *
     * <p>分页参数<strong>越界即拒绝</strong>而不是静默钳制
     * （{@code TASK_PAGE_SIZE_INVALID}）：把 {@code pageSize = 100000} 悄悄改成 100
     * 会让调用方以为「拿到了全部」，而它拿到的是第一页。
     *
     * @throws NexoraException 页码或每页条数越界
     */
    public TaskQuery {
        statuses = statuses == null ? List.of() : List.copyOf(statuses);
        types = types == null ? List.of() : List.copyOf(types);
        priorities = priorities == null ? List.of() : List.copyOf(priorities);
        if (pageNumber < 1) {
            throw new NexoraException(TaskErrorCode.TASK_PAGE_SIZE_INVALID, "页码必须从 1 开始：" + pageNumber);
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new NexoraException(
                    TaskErrorCode.TASK_PAGE_SIZE_INVALID,
                    "每页条数必须在 1.." + MAX_PAGE_SIZE + " 之间：" + pageSize);
        }
    }

    /**
     * 默认查询（第 1 页，每页 {@value #DEFAULT_PAGE_SIZE} 条，无过滤）。
     *
     * @return 查询条件
     */
    public static TaskQuery defaults() {
        return new TaskQuery(
                List.of(), List.of(), List.of(), null, null, null, null, null, null, null,
                false, 1, DEFAULT_PAGE_SIZE);
    }

    /**
     * 某项目内的任务列表（最热路径）。
     *
     * @param projectId  项目标识
     * @param pageNumber 页码
     * @param pageSize   每页条数
     * @return 查询条件
     */
    public static TaskQuery inProject(long projectId, int pageNumber, int pageSize) {
        return new TaskQuery(
                List.of(), List.of(), List.of(), null, null, projectId, null, null, null, null,
                false, pageNumber, pageSize);
    }

    /**
     * 偏移量（供 SQL 使用）。
     *
     * @return {@code (pageNumber - 1) * pageSize}
     */
    public int offset() {
        return (pageNumber - 1) * pageSize;
    }
}
