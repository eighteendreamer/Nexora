package com.nexora.task.adapter.input.web;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.task.adapter.input.web.dto.TaskBoardResponse;
import com.nexora.task.adapter.input.web.dto.TaskSummaryResponse;
import com.nexora.task.adapter.input.web.dto.TaskProjectOverviewResponse;
import com.nexora.task.adapter.input.web.dto.TaskTreeResponse;
import com.nexora.task.application.TaskHierarchyQueryService;
import com.nexora.task.application.TaskQueryService;
import com.nexora.task.application.query.TaskSummaryView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import jakarta.validation.constraints.Positive;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 项目内任务接口（列表 / 缺陷列表 / 子任务树 / 看板）。
 *
 * <p>对应 {@code 04-api-contract.md} §5，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>为什么有一部分任务接口挂在 {@code /api/v1/projects/{projectId}/} 下</strong>
 * （契约 §1.3）：项目内的任务列表是本模块的<strong>最热路径</strong>，且项目已由 URL
 * 指定。把它做成 {@code GET /api/v1/tasks?projectId=12} 会有三个损失：
 * ① 可见性判定从「一次 {@code isProjectVisible}」退化成「枚举全部可见项目再求交」；
 * ② 项目不可见时只能返回空列表（与「这个项目还没有任务」不可区分），
 * 而挂在项目下可以返回 404；③ 前端路由无法从 URL 直接看出「我在看某个项目的任务」。
 *
 * <p><strong>缺陷列表 {@code /issues} 不是新资源</strong>（契约 §5.2）：
 * 它是「任务列表 + {@code taskType ∈ {BUG, INCIDENT, IMPROVEMENT, TECHNICAL_DEBT}}」
 * 的语义别名，请求体与响应体与项目内任务列表<strong>逐字相同</strong>。
 * 为什么给一个别名而不是让前端传四个 {@code taskType}：<strong>「Issue 是什么」
 * 这个定义只有一个地方</strong>（后端），前端不需要知道「哪四个类型算 Issue」。
 *
 * <p><strong>树与看板不分页</strong>（决策 D53 / D52）：树的语义是「一次看全」
 * （受 {@code maxDepth} 限制），看板返回扁平列表（列由前端按 {@code status} 分组，
 * 后端不做「列」——那会引入「看板配置」这个新概念）。
 *
 * <p><strong>{@code /issues} 的模块守卫最易漏</strong>：它的前缀是 {@code /projects}，
 * 看起来属于 M06，但内容是 M08 的。{@link TaskWebConfiguration} 显式注册了它
 * （契约 §1.4 的提醒）。
 */
@Tag(name = "项目内任务", description = "项目维度的任务列表、缺陷列表、树视图与看板")
@RestController
@RequestMapping("/api/v1/projects/{projectId}")
public class TaskProjectController {

    private final TaskQueryService queryService;
    private final TaskHierarchyQueryService hierarchyQueryService;

    /**
     * 构造控制器。
     *
     * @param queryService          任务读用例（列表 / 缺陷 / 看板）
     * @param hierarchyQueryService 层级读用例（树）
     */
    public TaskProjectController(
            TaskQueryService queryService, TaskHierarchyQueryService hierarchyQueryService) {
        this.queryService = queryService;
        this.hierarchyQueryService = hierarchyQueryService;
    }

    /**
     * 项目内任务列表。
     *
     * <p><strong>项目内列表永不因可见性降级</strong>：项目已确定可见，可见性条件退化为
     * {@code project_id = ?}。不可见一律 404 {@code TASK_PROJECT_NOT_FOUND}，
     * 不返回空列表——空列表会让前端把「这个项目不归你」读成「这个项目还没有任务」。
     *
     * @param projectId          项目标识
     * @param status             状态筛选（单值），可为 {@code null}
     * @param taskType           类型筛选（单值），可为 {@code null}
     * @param assigneeEmployeeId 负责人筛选，可为 {@code null}
     * @param cycleId            迭代筛选，可为 {@code null}
     * @param pageNumber         页码，从 1 开始
     * @param pageSize           每页条数（上限 100）
     * @return 分页结果
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    @Operation(summary = "查询项目内任务列表")
    @RequiresPermission("task:view")
    @GetMapping("/tasks")
    public Result<PageResult<TaskSummaryResponse>> list(
            @PathVariable @Positive long projectId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String taskType,
            @RequestParam(required = false) Long assigneeEmployeeId,
            @RequestParam(required = false) Long cycleId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<TaskSummaryView> slice = queryService.projectTasks(
                projectId,
                TaskWebSupport.statusesOf(status),
                TaskWebSupport.typesOf(taskType),
                assigneeEmployeeId,
                cycleId,
                keyword,
                pageNumber,
                pageSize);
        return Result.success(
                PageResult.of(
                        slice.items().stream().map(TaskSummaryResponse::from).toList(),
                        slice.pageNumber(),
                        slice.pageSize(),
                        slice.total()));
    }

    /** 项目任务概览。 */
    @Operation(summary = "查询项目任务概览")
    @RequiresPermission("task:view")
    @GetMapping("/tasks/overview")
    public Result<TaskProjectOverviewResponse> overview(
            @PathVariable @Positive long projectId) {
        return Result.success(TaskProjectOverviewResponse.from(queryService.projectOverview(projectId)));
    }

    /**
     * 缺陷列表（任务列表 + {@code taskType} 过滤的语义别名）。
     *
     * <p><strong>响应形状与项目内任务列表逐字相同</strong>（契约 §5.2）：
     * 它不是新资源，只是强制加上了四类 {@code taskType} 的 {@code IN} 条件。
     * {@code taskType} 可选，用于在这四类里再筛一类。
     *
     * @param projectId          项目标识
     * @param taskType           类型筛选（可选，仅限四类之一），可为 {@code null}
     * @param status             状态筛选（单值），可为 {@code null}
     * @param assigneeEmployeeId 负责人筛选，可为 {@code null}
     * @param pageNumber         页码，从 1 开始
     * @param pageSize           每页条数（上限 100）
     * @return 分页结果
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    @Operation(summary = "查询缺陷列表")
    @RequiresPermission("task:view")
    @GetMapping("/issues")
    public Result<PageResult<TaskSummaryResponse>> issues(
            @PathVariable @Positive long projectId,
            @RequestParam(required = false) String taskType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long assigneeEmployeeId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<TaskSummaryView> slice = queryService.issues(
                projectId,
                TaskWebSupport.typeOf(taskType),
                TaskWebSupport.statusesOf(status),
                assigneeEmployeeId,
                keyword,
                pageNumber,
                pageSize);
        return Result.success(
                PageResult.of(
                        slice.items().stream().map(TaskSummaryResponse::from).toList(),
                        slice.pageNumber(),
                        slice.pageSize(),
                        slice.total()));
    }

    /**
     * 子任务树视图（嵌套结构，<strong>不分页</strong>）。
     *
     * <p><strong>树不能分页</strong>（决策 D53）：分页会切断父子关系。
     * 响应形状是 {@code {items, total}} 而不是分页结构，{@code total} 是
     * <strong>节点总数</strong>（不是根数）。排序固定 {@code path ASC, id ASC}
     * ——<strong>必须按 {@code path}</strong>，否则树的前序关系会乱。
     *
     * <p>{@code maxDepth} 默认用配置值（{@code nexora.task.tree.max-depth}）。
     * 节点数超过阈值（{@code MAX_TREE_NODES}）时应用层收窄结果并带
     * {@code degradations}——「降级为只返回顶层」比返回一个超时更友好。
     *
     * @param projectId 项目标识
     * @param rootTaskId 子树根标识，可为 {@code null}（返回整个项目）
     * @param taskType   类型筛选（单值），可为 {@code null}
     * @param maxDepth   最大展开深度，可为 {@code null}（用配置值）
     * @return 树视图
     */
    @Operation(summary = "查询子任务树")
    @RequiresPermission("task:view")
    @GetMapping("/tasks/tree")
    public Result<TaskTreeResponse> tree(
            @PathVariable @Positive long projectId,
            @RequestParam(required = false) Long rootTaskId,
            @RequestParam(required = false) String taskType,
            @RequestParam(required = false) Integer maxDepth) {
        return Result.success(
                TaskTreeResponse.from(hierarchyQueryService.tree(
                        projectId, rootTaskId, TaskWebSupport.typeOf(taskType), maxDepth)),
                hierarchyQueryService.degradations());
    }

    /**
     * 看板视图（<strong>扁平列表</strong> + 迭代信息）。
     *
     * <p><strong>返回扁平列表，列由前端按 {@code status} 分组</strong>（决策 D52）：
     * 后端不做「列」——那会引入「看板配置」这个新概念（列有哪些、顺序、WIP 上限），
     * 而 {@code 00-scope} §18 没有它。
     *
     * <p>{@code cycle} 字段来自 M06 的 {@code cyclesOf}（M08 只存 {@code cycle_id}），
     * M06 不可用时为 {@code null} 并带 {@code degradations}。
     *
     * @param projectId          项目标识
     * @param cycleId            迭代筛选（迭代看板），可为 {@code null}
     * @param assigneeEmployeeId 负责人筛选（泳道），可为 {@code null}
     * @param pageNumber         页码，从 1 开始
     * @param pageSize           每页条数（上限 100）
     * @return 看板视图
     */
    @Operation(summary = "查询看板视图")
    @RequiresPermission("task:view")
    @GetMapping("/tasks/board")
    public Result<TaskBoardResponse> board(
            @PathVariable @Positive long projectId,
            @RequestParam(required = false) Long cycleId,
            @RequestParam(required = false) Long assigneeEmployeeId,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "100") int pageSize) {
        return Result.success(
                TaskBoardResponse.from(
                        queryService.board(
                                projectId, cycleId, assigneeEmployeeId, pageNumber, pageSize)),
                queryService.degradations());
    }
}
