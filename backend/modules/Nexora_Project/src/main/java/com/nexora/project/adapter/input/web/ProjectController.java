package com.nexora.project.adapter.input.web;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.project.adapter.input.web.dto.ArchiveProjectRequest;
import com.nexora.project.adapter.input.web.dto.CreateProjectRequest;
import com.nexora.project.adapter.input.web.dto.IdResponse;
import com.nexora.project.adapter.input.web.dto.ProjectDetailResponse;
import com.nexora.project.adapter.input.web.dto.ProjectListItemResponse;
import com.nexora.project.adapter.input.web.dto.TransferLeadRequest;
import com.nexora.project.adapter.input.web.dto.UpdateProjectRequest;
import com.nexora.project.application.ProjectCommandService;
import com.nexora.project.application.ProjectQueryService;
import com.nexora.project.application.command.CreateProjectCommand;
import com.nexora.project.application.command.TransferLeadCommand;
import com.nexora.project.application.command.UpdateProjectCommand;
import com.nexora.project.application.query.ProjectListView;
import com.nexora.project.domain.ProjectErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 项目主聚合接口（列表 / 详情 / 创建 / 更新 / 转移负责人 / 归档）。
 *
 * <p>对应 {@code 04-api-contract.md} §2，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>租户不接受客户端传入</strong>（契约 §1.2）：一律取自服务端上下文
 * （{@code TenantContext}，由 {@code ProjectAccessGuard} 读取）。
 * 做成可传入的参数会让任何持有 {@code project:view} 的用户读到别的租户的项目，
 * 而这类越权不会报错，只会静默串数据。
 *
 * <p><strong>{@code organizationId} 在接口里有三种角色</strong>（契约 §1.4）：
 * 创建时是「归属声明」（须在可见范围内）、列表时是「收窄条件」（不可见则返回空列表
 * 而不是 403——避免探测企业是否存在）、详情与子资源时<strong>不接受</strong>。
 *
 * <p><strong>权限点写在方法上而不是类上</strong>（{@code 05-permission-matrix.md} §5.3）：
 * 类级注解 + 方法级覆盖依赖「方法级优先」这一条实现细节，
 * 一旦拦截器实现改成「合并」，写接口会静默降级为只读权限。
 *
 * <p><strong>数据范围与项目角色的判定不在这里</strong>：拦截器拿不到 {@code {id}}
 * 对应的项目，因此「可见性 → 归档状态 → 项目角色」三步全部在应用层
 * （{@code ProjectAccessGuard}）。控制器只做「解析入参 → 调用例 → 包装响应」。
 *
 * <p><strong>统计接口不在这里</strong>：它有独立的响应形状与语义边界
 * （只含 M06 自有数据），放在 {@link ProjectStatisticsController}。
 */
@Tag(name = "项目", description = "项目主聚合的查询与维护")
@RestController
@RequestMapping("/api/v1/projects")
public class ProjectController {

    private final ProjectCommandService commandService;
    private final ProjectQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param commandService 项目写用例
     * @param queryService   项目读用例
     */
    public ProjectController(
            ProjectCommandService commandService, ProjectQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    /**
     * 项目列表。
     *
     * <p>{@code leadEmployeeId} 当前<strong>不支持</strong>：仓储的查询条件对象没有
     * 该维度，静默忽略会让用户以为「筛过了」。请求它会被显式拒绝（400）。
     *
     * <p>组织模块不可用时，企业名 / 姓名会是 {@code null}，同时响应里带
     * {@code degradations}（契约 §1.6）——「降级了」必须对前端可见。
     *
     * @param organizationId   归属企业筛选，可为 {@code null}
     * @param status           状态筛选（{@code ACTIVE} / {@code ARCHIVED}），可为 {@code null}
     * @param leadEmployeeId   负责人筛选（当前不支持），可为 {@code null}
     * @param memberEmployeeId 成员筛选，可为 {@code null}
     * @param keyword          关键字（匹配编码或名称），可为 {@code null}
     * @param page             页码
     * @param pageSize         每页条数（上限 100）
     * @return 分页结果
     */
    @Operation(summary = "查询项目列表")
    @RequiresPermission("project:view")
    @GetMapping
    public Result<PageResult<ProjectListItemResponse>> list(
            @RequestParam(required = false) Long organizationId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long leadEmployeeId,
            @RequestParam(required = false) Long memberEmployeeId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<com.nexora.project.application.query.ProjectListView> slice =
                queryService.list(
                        organizationId,
                        status,
                        memberEmployeeId,
                        leadEmployeeId,
                        keyword,
                        page,
                        pageSize);
        return Result.success(
                PageResult.of(
                        slice.items().stream().map(ProjectListItemResponse::from).toList(),
                        slice.pageNumber(),
                        slice.pageSize(),
                        slice.total()),
                queryService.degradations());
    }

    /**
     * 我的项目：当前登录用户作为 {@code ACTIVE} 成员参与的项目。
     *
     * <p>独立接口而不是 {@code GET /projects?scope=mine}（契约 §3.5）：
     * 它<strong>不需要数据范围解析</strong>（少一次 M03 调用），
     * 而让列表接口承担两种语义会让分页与排序的默认值难以同时满足两者。
     *
     * <p>无账号 / 无员工档案时返回<strong>空列表</strong>而不是报错：
     * 平台管理员可能没有员工档案，这不是错误。
     *
     * @return 项目列表（按最近活跃排序）
     */
    @Operation(summary = "查询我参与的项目")
    @RequiresPermission("project:view")
    @GetMapping("/my")
    public Result<List<ProjectListItemResponse>> myProjects() {
        return Result.success(
                queryService.myProjects().stream().map(ProjectListItemResponse::from).toList(),
                queryService.degradations());
    }

    /**
     * 项目详情。
     *
     * <p>返回 {@code version} 供更新接口做乐观锁；不含迭代 / 里程碑 / 标签 / 视图
     * （它们各有独立接口，一次性聚合会让详情变成最慢的接口）。
     *
     * @param id              项目标识
     * @param includeInactive 是否包含 {@code INACTIVE} 成员（「历史成员」视角）
     * @return 详情
     */
    @Operation(summary = "查询项目详情")
    @RequiresPermission("project:view")
    @GetMapping("/{id}")
    public Result<ProjectDetailResponse> detail(
            @PathVariable long id,
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        return Result.success(
                ProjectDetailResponse.from(queryService.detail(id, includeInactive)),
                queryService.degradations());
    }

    /**
     * 创建项目。
     *
     * <p>创建者与指定的负责人自动成为 {@code OWNER} 成员（契约 §2.1）：
     * 否则「刚建的项目自己改不了设置」。创建者解析不到员工档案时不自动加成员，
     * 项目仍创建成功。
     *
     * @param request 创建请求
     * @return 新项目标识（201）
     */
    @Operation(summary = "创建项目")
    @RequiresPermission("project:create")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<IdResponse> create(@Valid @RequestBody CreateProjectRequest request) {
        long projectId = commandService.create(new CreateProjectCommand(
                request.organizationId(), request.code(), request.name(), request.description(),
                request.leadEmployeeId(), request.startDate(), request.targetDate(),
                ProjectWebSupport.fieldValues(request.customFields()),
                request.projectType(), request.healthStatus(), request.repoUrl()));
        return Result.success(new IdResponse(projectId));
    }

    /**
     * 更新项目（局部更新）。
     *
     * <p>{@code code} <strong>不可修改</strong>：它会被外部系统引用。
     * 请求里带 {@code code} 直接返回 {@code PROJECT_CODE_INVALID}——
     * 若只是静默忽略，调用方会以为改成功了。
     *
     * @param id      项目标识
     * @param request 更新请求
     * @return 空响应
     */
    @Operation(summary = "更新项目")
    @RequiresPermission("project:update")
    @PatchMapping("/{id}")
    public Result<Void> update(
            @PathVariable long id, @Valid @RequestBody UpdateProjectRequest request) {
        if (request.code() != null && !request.code().isBlank()) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_CODE_INVALID,
                    "项目编码不可修改（它会被外部系统引用）：" + request.code());
        }
        commandService.update(id, new UpdateProjectCommand(
                request.name(), request.description(), request.leadEmployeeId(),
                request.startDate(), request.targetDate(), request.version(), request.confirmed(),
                request.projectType(), request.healthStatus(), request.repoUrl()));
        return Result.success();
    }

    /**
     * 转移负责人（<strong>高危</strong>，需 {@code confirmed: true}）。
     *
     * <p>独立接口而不是 {@code PATCH} 的一个字段（决策 D66）：转移项目控制权需要
     * 独立的<strong>高危审计动作名</strong>，混在 {@code PATCH} 里会让「改个名字」
     * 与「换负责人」走同一条审计动作，排查时无法区分。
     *
     * @param id      项目标识
     * @param request 转移请求
     * @return 空响应
     */
    @Operation(summary = "转移项目负责人")
    @RequiresPermission("project:update")
    @PostMapping("/{id}/transfer-lead")
    public Result<Void> transferLead(
            @PathVariable long id, @Valid @RequestBody TransferLeadRequest request) {
        commandService.transferLead(id, new TransferLeadCommand(
                request.newLeadEmployeeId(),
                Boolean.TRUE.equals(request.keepOldLeadAsOwner()),
                Boolean.TRUE.equals(request.confirmed())));
        return Result.success();
    }

    /**
     * 归档项目（<strong>高危</strong>，需 {@code confirmed: true}）。
     *
     * <p><strong>归档不做任何数据变更</strong>（决策 D25）：不关迭代、不动成员。
     * 「归档时自动关闭进行中的迭代」看起来贴心，但它会让归档带上不可见的副作用，
     * 而恢复归档时无法还原（迭代已经关了，不知道原来哪个是进行中）。
     *
     * @param id      项目标识
     * @param request 归档请求
     * @return 空响应（204）
     */
    @Operation(summary = "归档项目")
    @RequiresPermission("project:archive")
    @PostMapping("/{id}/archive")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Result<Void> archive(
            @PathVariable long id, @Valid @RequestBody ArchiveProjectRequest request) {
        commandService.archive(id, Boolean.TRUE.equals(request.confirmed()));
        return Result.success();
    }

    /**
     * 恢复归档（<strong>不</strong>需要二次确认，决策 D69）。
     *
     * <p>恢复无破坏性：它只是把只读改回可写。给它加确认是噪音，
     * 而噪音会让用户对真正的确认弹窗脱敏。
     *
     * @param id 项目标识
     * @return 空响应（204）
     */
    @Operation(summary = "恢复归档")
    @RequiresPermission("project:archive")
    @PostMapping("/{id}/unarchive")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Result<Void> unarchive(@PathVariable long id) {
        commandService.unarchive(id);
        return Result.success();
    }
}
