package com.nexora.task.adapter.input.web;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.task.adapter.input.web.dto.AssignTaskRequest;
import com.nexora.task.adapter.input.web.dto.ChangeTaskTypeRequest;
import com.nexora.task.adapter.input.web.dto.CreateTaskRequest;
import com.nexora.task.adapter.input.web.dto.TaskDetailResponse;
import com.nexora.task.adapter.input.web.dto.TaskSummaryResponse;
import com.nexora.task.adapter.input.web.dto.TaskRequirementSummaryResponse;
import com.nexora.task.adapter.input.web.dto.UpdateTaskRequest;
import com.nexora.task.application.TaskCommandService;
import com.nexora.task.application.TaskDetailQueryService;
import com.nexora.task.application.TaskQueryService;
import com.nexora.task.application.TaskRequirementSummaryQueryService;
import com.nexora.task.application.query.TaskSummaryView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 任务主聚合接口（任务池列表 / 详情 / 创建 / 更新 / 改类型 / 分配负责人）。
 *
 * <p>对应 {@code 04-api-contract.md} §3，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>租户不接受客户端传入</strong>（契约 §1.11）：一律取自服务端上下文
 * （{@code TenantContext}，由 {@code TaskAccessGuard} 读取）。做成可传入的参数会让
 * 任何持有 {@code task:view} 的用户读到别的租户的任务，而这类越权不会报错，
 * 只会静默串数据。M08 <strong>也不接收也不返回 {@code organizationId}</strong>
 * ——企业维度由项目可见性传递。
 *
 * <p><strong>权限点写在方法上而不是类上</strong>（{@code 05-permission-matrix.md} §5.2）：
 * 类级注解 + 方法级覆盖依赖「方法级优先」这一条实现细节，一旦拦截器实现改成
 * 「合并」，写接口会静默降级为只读权限。
 *
 * <p><strong>路径参数用描述性命名</strong>（契约 §1.10）：{@code {taskId}} 而不是
 * {@code {tid}}——契约是给人读的，{@code {tid}} 在 OpenAPI 文档里无法自解释。
 *
 * <p><strong>数据范围与项目角色的判定不在这里</strong>：拦截器拿不到 {@code {taskId}}
 * 对应的任务，因此「可见性 → 项目归档 → 项目角色」三步全部在应用层
 * （{@code TaskAccessGuard}）。控制器只做「解析入参 → 调用例 → 包装响应」。
 *
 * <p><strong>状态流转、层级、评论、附件、关联、工时、变更记录、自定义字段
 * 都不在这里</strong>：它们有各自的权限点与请求形状，拆到独立控制器可以让每个类
 * 都留在 Checkstyle 的 300 行门禁内，也让「一个类一个职责」在文件层面可见。
 */
@Tag(name = "任务", description = "任务主聚合的查询与维护")
@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {

    private final TaskCommandService commandService;
    private final TaskQueryService queryService;
    private final TaskRequirementSummaryQueryService requirementSummaryQueryService;
    private final TaskDetailQueryService detailQueryService;

    /**
     * 构造控制器。
     *
     * @param commandService     任务写用例
     * @param queryService       任务读用例（列表）
     * @param detailQueryService 任务详情读用例（写接口回读详情）
     */
    public TaskController(
            TaskCommandService commandService,
            TaskQueryService queryService,
            TaskRequirementSummaryQueryService requirementSummaryQueryService,
            TaskDetailQueryService detailQueryService) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.requirementSummaryQueryService = requirementSummaryQueryService;
        this.detailQueryService = detailQueryService;
    }

    /**
     * 任务池（跨项目列表）。
     *
     * <p>可见性走 M06 的可见项目集合；M06 不可用时<strong>降级为空列表 +
     * {@code degradations}</strong>（契约 §1.7 第 1 条）。降级方向指向「看得少」
     * 而不是「看得多」——拿不到可见范围时返回空列表是唯一不会泄露数据的选项
     * （返回「全部」是越权，不是降级）。
     *
     * <p><strong>不接受 {@code sort} / {@code order}</strong>（决策 D62 的延续）：
     * 排序固定 {@code updated_at DESC, id DESC}，客户端排序会让索引失效。
     *
     * @param projectId          按项目筛选，可为 {@code null}（不传 = 任务池）
     * @param status             状态筛选（单值），可为 {@code null}
     * @param taskType           类型筛选（单值），可为 {@code null}
     * @param assigneeEmployeeId 「我负责的」筛选，可为 {@code null}
     * @param reporterEmployeeId 「我提的」筛选，可为 {@code null}
     * @param dueBefore          到期日上界，可为 {@code null}
     * @param pageNumber         页码，从 1 开始
     * @param pageSize           每页条数（上限 100）
     * @return 分页结果
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    @Operation(summary = "查询任务池列表")
    @RequiresPermission("task:view")
    @GetMapping
    public Result<PageResult<TaskSummaryResponse>> list(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long requirementId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String taskType,
            @RequestParam(required = false) Long assigneeEmployeeId,
            @RequestParam(required = false) Long reporterEmployeeId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate dueBefore,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<TaskSummaryView> slice = queryService.list(
                TaskWebSupport.statusesOf(status),
                TaskWebSupport.typesOf(taskType),
                assigneeEmployeeId,
                reporterEmployeeId,
                projectId,
                requirementId,
                keyword,
                dueBefore,
                pageNumber,
                pageSize);
        return Result.success(
                PageResult.of(
                        slice.items().stream().map(TaskSummaryResponse::from).toList(),
                        slice.pageNumber(),
                        slice.pageSize(),
                        slice.total()),
                queryService.degradations());
    }

    /**
     * 创建任务 / 缺陷。
     *
     * <p><strong>返回 {@code 201} 且响应体是完整详情（含 {@code allowedActions} 与
     * {@code governor}）</strong>（决策 D47）：前端创建成功后通常会原地跳转到详情页，
     * 若创建响应不含 {@code allowedActions}，前端就要多发一次详情请求——
     * 而这一次请求的结果可能与创建响应不一致（并发）。返回完整详情更简单也更一致。
     *
     * <p><strong>不接收幂等键</strong>（契约 §1.12）：重复提交会产生两条任务
     * （{@code code} 不同）。这是接受的——与 M07 一致。
     *
     * @param request 创建请求
     * @return 创建结果详情
     */
    @Operation(summary = "创建任务")
    @RequiresPermission("task:create")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<TaskDetailResponse> create(@Valid @RequestBody CreateTaskRequest request) {
        long taskId = commandService.create(request.toCommand());
        return Result.success(TaskDetailResponse.from(detailQueryService.detail(taskId)));
    }

    /**
     * 任务详情（<strong>含 {@code allowedActions} 与 {@code governor}，契约 §3.3</strong>）。
     *
     * <p>{@code allowedActions} 由后端给出，前端不判断状态——自己维护一份流转表
     * 必然与后端漂移（{@code 00-scope} §四第 5 条）。{@code governor} 让治理者
     * 看到可点的按钮（<strong>O-25 的正面解决</strong>）：前端判断「能否作为 OWNER
     * 操作」必须用 {@code myRole} <strong>与</strong> {@code governor} 两者，
     * 因为治理者的 {@code myRole} 也是 {@code null}。
     *
     * @param taskId 任务标识
     * @return 详情
     */
    @Operation(summary = "查询任务详情")
    @RequiresPermission("task:view")
    @GetMapping("/{taskId}")
    public Result<TaskDetailResponse> detail(@PathVariable long taskId) {
        // ⚠️ 必须带 degradations：契约 §1.7 第 2 / 3 条要求详情的
        //    「myRole = null」「空标签列表」**同时**给出降级记录，
        //    否则前端无法区分「本来就没有」与「项目模块挂了」。
        return Result.success(
                TaskDetailResponse.from(detailQueryService.detail(taskId)),
                detailQueryService.degradations());
    }

    /** 查询需求关联任务的全量总数与已完成数。 */
    @Operation(summary = "查询需求关联任务汇总")
    @RequiresPermission("task:view")
    @GetMapping("/requirement-summary")
    public Result<TaskRequirementSummaryResponse> requirementSummary(@RequestParam long requirementId) {
        return Result.success(TaskRequirementSummaryResponse.from(
                requirementSummaryQueryService.summary(requirementId)));
    }

    /**
     * 更新任务基本信息（{@code PATCH} 语义）。
     *
     * <p><strong>只改标题 / 描述 / 优先级 / 截止日期 / 预估工时 / 迭代</strong>
     * （契约 §3.4）：{@code taskType} 走 {@code POST /{taskId}/type}、
     * {@code assigneeEmployeeId} 走 {@code PUT /{taskId}/assignee}、
     * {@code parentId} 走 {@code PUT /{taskId}/parent}、
     * {@code status} 走 §4 的状态流转接口。{@code projectId} / {@code code} /
     * {@code reporterEmployeeId} <strong>不可改</strong>。
     *
     * <p><strong>{@code version} 必填</strong>：缺失返回 400，<strong>不是</strong>
     * 「跳过检查」——那会让并发保护形同虚设。
     *
     * @param taskId  任务标识
     * @param request 更新请求
     * @return 更新后的完整详情
     */
    @Operation(summary = "更新任务基本信息")
    @RequiresPermission("task:update")
    @PatchMapping("/{taskId}")
    public Result<TaskDetailResponse> update(
            @PathVariable long taskId, @Valid @RequestBody UpdateTaskRequest request) {
        commandService.update(taskId, request.toCommand());
        return Result.success(TaskDetailResponse.from(detailQueryService.detail(taskId)));
    }

    /**
     * 变更任务类型（<strong>高危</strong>，需二次确认）。
     *
     * <p><strong>为什么单独一个端点</strong>（决策 D50）：改类型会改变任务的
     * 可达状态集合（{@code BUG} 才能 {@code verify} / {@code reopen}），
     * 因此它需要自己的二次确认与自己的审计动作（{@code task.type.change}）。
     * 把它藏在 {@code PATCH} 里会让「高危」这个属性丢失——而 {@code PATCH}
     * 是低频审计的。
     *
     * <p>仅当 {@code status = TODO} 时可改，否则 {@code TASK_TYPE_CHANGE_NOT_ALLOWED}
     * （409）。漏传 {@code confirmed} 返回 428（不是被当成未确认的 400）。
     *
     * @param taskId  任务标识
     * @param request 改类型请求
     * @return 变更后的完整详情
     */
    @Operation(summary = "变更任务类型")
    @RequiresPermission("task:update")
    @PostMapping("/{taskId}/type")
    public Result<TaskDetailResponse> changeType(
            @PathVariable long taskId, @Valid @RequestBody ChangeTaskTypeRequest request) {
        commandService.changeType(taskId, request.toCommand());
        return Result.success(TaskDetailResponse.from(detailQueryService.detail(taskId)));
    }

    /**
     * 分配 / 变更负责人（{@code PUT} 语义）。
     *
     * <p><strong>为什么用 {@code PUT} 而不是 {@code PATCH}</strong>（决策 D49）：
     * 「负责人」是一个槽位，{@code PUT} 表达「把它设成这个值」（含设为 {@code null}
     * = 取消分配）。{@code PATCH} 无法区分「不改」与「设为 null」。
     *
     * <p>负责人必须是项目的 ACTIVE 成员，否则
     * {@code TASK_ASSIGNEE_NOT_PROJECT_MEMBER}（由应用层调 M06 校验）。
     *
     * @param taskId  任务标识
     * @param request 分配请求
     * @return 更新后的完整详情
     */
    @Operation(summary = "分配负责人")
    @RequiresPermission("task:assign")
    @PutMapping("/{taskId}/assignee")
    public Result<TaskDetailResponse> assign(
            @PathVariable long taskId, @Valid @RequestBody AssignTaskRequest request) {
        commandService.assign(taskId, request.toCommand());
        return Result.success(TaskDetailResponse.from(detailQueryService.detail(taskId)));
    }
}
