package com.nexora.tenant.adapter.input.web;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.core.tenant.TenantSession;
import com.nexora.tenant.adapter.input.web.dto.ChangeTenantStatusRequest;
import com.nexora.tenant.adapter.input.web.dto.CreateTenantRequest;
import com.nexora.tenant.adapter.input.web.dto.SwitchTenantRequest;
import com.nexora.tenant.adapter.input.web.dto.TenantDetailResponse;
import com.nexora.tenant.adapter.input.web.dto.TenantResponse;
import com.nexora.tenant.adapter.input.web.dto.UpdateTenantRequest;
import com.nexora.tenant.application.TenantCommandService;
import com.nexora.tenant.application.TenantQueryService;
import com.nexora.tenant.application.command.ChangeTenantStatusCommand;
import com.nexora.tenant.application.command.CreateTenantCommand;
import com.nexora.tenant.application.command.UpdateTenantCommand;
import com.nexora.tenant.domain.TenantErrorCode;
import com.nexora.tenant.domain.model.Tenant;
import com.nexora.tenant.domain.model.TenantStatus;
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
 * 租户生命周期与上下文接口。
 *
 * <p>对应 {@code 04-api-contract.md} 第 2、6 节。权限点命名见
 * {@code 05-permission-matrix.md}。
 */
@Tag(name = "租户", description = "租户生命周期与租户上下文")
@RestController
@RequestMapping("/api/v1/tenants")
public class TenantController {

    private final TenantCommandService commandService;
    private final TenantQueryService queryService;
    private final CurrentOperatorResolver operatorResolver;

    /** 作用域守卫（平台级可跨租户；租户级只能碰自己的）。 */
    private final TenantScopeGuard scopeGuard;

    public TenantController(
            TenantCommandService commandService,
            TenantQueryService queryService,
            CurrentOperatorResolver operatorResolver,
            TenantScopeGuard scopeGuard) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.operatorResolver = operatorResolver;
        this.scopeGuard = scopeGuard;
    }

    // ------------------------------------------------------------ 生命周期

    /**
     * 创建租户。
     *
     * @param request 创建请求
     * @return 新建或既有的租户
     */
    @Operation(summary = "创建租户")
    // ⚠️ 平台级：宾语是「一个租户整体」，且本端点无路径 tenantId 可供守卫比对。
    @RequiresPermission("tenant:platform:create")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<TenantResponse> create(@Valid @RequestBody CreateTenantRequest request) {
        Tenant tenant = commandService.createTenant(
                new CreateTenantCommand(
                        request.code(), request.name(), request.ownerUserId(), request.expiredAt()),
                operatorResolver.resolve());
        return Result.success(TenantResponse.from(tenant));
    }

    /**
     * 分页查询租户。
     *
     * @param status   状态筛选
     * @param keyword  关键字，匹配编码或名称
     * @param page     页码，从 1 开始
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @Operation(summary = "分页查询租户")
    @RequiresPermission("tenant:view")
    @GetMapping
    public Result<PageResult<TenantResponse>> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {

        TenantStatus statusFilter = (status == null || status.isBlank())
                ? null
                : TenantStatus.valueOf(status);
        // ⚠️ 非平台级调用者**只能看到自己的租户**（`tenant:view` 租户所有者也有）——
        //    否则「列出租户」就是一份跨租户名录。
        if (this.scopeGuard.scopedToOwnTenant()) {
            Tenant own = queryService.getTenant(TenantContext.requireId());
            return Result.success(
                    PageResult.of(List.of(TenantResponse.from(own)), 1, 1, 1));
        }
        PageSlice<Tenant> slice =
                queryService.listTenants(statusFilter, keyword, page, pageSize);

        List<TenantResponse> records =
                slice.items().stream().map(TenantResponse::from).toList();
        return Result.success(
                PageResult.of(records, slice.pageNumber(), slice.pageSize(), slice.total()));
    }

    /**
     * 查询租户详情。
     *
     * @param id 租户标识
     * @return 租户详情，含统计
     */
    @Operation(summary = "查询租户详情")
    @RequiresPermission("tenant:view")
    @GetMapping("/{id}")
    public Result<TenantDetailResponse> detail(@PathVariable long id) {
        this.scopeGuard.requireAccessible(id);
        Tenant tenant = queryService.getTenant(id);
        TenantDetailResponse response = new TenantDetailResponse(
                tenant.getId(),
                tenant.getCode().value(),
                tenant.getName().value(),
                tenant.getStatus().name(),
                tenant.getExpiredAt(),
                tenant.isExpired(),
                tenant.getCreatedAt(),
                tenant.getUpdatedAt(),
                queryService.listMembers(id).size(),
                queryService.countActiveOwners(id),
                queryService.countOverriddenSettings(id),
                queryService.countEnabledFeatures(id));
        return Result.success(response);
    }

    /**
     * 修改租户。
     *
     * @param id      租户标识
     * @param request 修改请求
     * @return 修改后的租户
     */
    @Operation(summary = "修改租户")
    @RequiresPermission("tenant:update")
    @PatchMapping("/{id}")
    public Result<TenantResponse> update(
            @PathVariable long id, @Valid @RequestBody UpdateTenantRequest request) {
        this.scopeGuard.requireAccessible(id);
        Tenant tenant = commandService.updateTenant(
                id,
                new UpdateTenantCommand(request.name(), request.expiredAt()),
                operatorResolver.resolve());
        return Result.success(TenantResponse.from(tenant));
    }

    /**
     * 启用租户。
     *
     * @param id      租户标识
     * @param request 状态变更请求
     * @return 变更后的租户
     */
    @Operation(summary = "启用租户")
    @RequiresPermission("tenant:platform:disable")
    @PostMapping("/{id}/enable")
    public Result<TenantResponse> enable(
            @PathVariable long id, @Valid @RequestBody ChangeTenantStatusRequest request) {
        return Result.success(TenantResponse.from(changeStatus(
                id, ChangeTenantStatusCommand.TenantStatusAction.ENABLE, request)));
    }

    /**
     * 禁用租户（高危）。
     *
     * @param id      租户标识
     * @param request 状态变更请求，confirmed 必须为 true
     * @return 变更后的租户
     */
    @Operation(summary = "禁用租户")
    @RequiresPermission("tenant:platform:disable")
    @PostMapping("/{id}/disable")
    public Result<TenantResponse> disable(
            @PathVariable long id, @Valid @RequestBody ChangeTenantStatusRequest request) {
        return Result.success(TenantResponse.from(changeStatus(
                id, ChangeTenantStatusCommand.TenantStatusAction.DISABLE, request)));
    }

    /**
     * 归档租户（高危，终态）。
     *
     * @param id      租户标识
     * @param request 状态变更请求，confirmed 必须为 true
     * @return 变更后的租户
     */
    @Operation(summary = "归档租户")
    // ⚠️ 平台级（O-68 家族）：归档是**终态**，不可逆。
    @RequiresPermission("tenant:platform:archive")
    @PostMapping("/{id}/archive")
    public Result<TenantResponse> archive(
            @PathVariable long id, @Valid @RequestBody ChangeTenantStatusRequest request) {
        return Result.success(TenantResponse.from(changeStatus(
                id, ChangeTenantStatusCommand.TenantStatusAction.ARCHIVE, request)));
    }

    // ------------------------------------------------------------ 租户上下文

    /**
     * 查询当前租户。
     *
     * @return 当前会话绑定的租户
     */
    @Operation(summary = "查询当前租户")
    @GetMapping("/current")
    public Result<TenantResponse> current() {
        return Result.success(TenantResponse.from(queryService.currentTenant()));
    }

    /**
     * 查询我可访问的租户（租户切换器）。
     *
     * @return 生效中的租户列表
     */
    @Operation(summary = "查询我可访问的租户")
    @GetMapping("/mine")
    public Result<List<TenantResponse>> mine() {
        return Result.success(queryService.myTenants(operatorResolver.resolve()).stream()
                .map(TenantResponse::from)
                .toList());
    }

    /**
     * 切换租户。
     *
     * <p><strong>切换的是「会话中的当前租户」，不是「本请求的上下文」</strong>
     * （{@code docs/OPEN-DECISIONS.md} O-1）。原实现写的是 {@code TenantContext}，
     * 而那是<strong>按请求</strong>的：Web 层拦截器在请求结束时会把线程上下文恢复成
     * 进入前的值，于是那次写入随响应一起消失——**切换看起来成功（返回 200），实际从未生效**。
     * 它不报错，只是下一个请求又回到原租户，属于典型的静默故障。
     *
     * <p>改为写 {@link TenantSession} 后，切换落在跨请求存活的会话上，
     * 后续请求由租户拦截器从会话还原，切换才真正生效。
     *
     * <p><strong>归属校验仍然保留在服务端</strong>：只允许切到「当前用户所属」的租户。
     * 这是本接口在 O-1 之后<strong>更有价值</strong>的原因——此前租户由请求头自报，
     * 客户端本就可以直接换一个头来「切换」，服务端无从校验；
     * 现在租户以会话为准，本接口成了唯一的合法切换入口，越权判定才有意义。
     *
     * @param request 切换请求
     * @return 切换后的租户
     */
    @Operation(summary = "切换租户")
    @PostMapping("/switch")
    public Result<TenantResponse> switchTenant(@Valid @RequestBody SwitchTenantRequest request) {
        long target = request.tenantId();
        String userId = operatorResolver.resolve();

        // 越权防护：只能切到自己所属的租户
        boolean allowed = queryService.myTenants(userId).stream()
                .anyMatch(tenant -> tenant.getId() == target);
        if (!allowed) {
            throw new NexoraException(
                    TenantErrorCode.TENANT_NOT_ACCESSIBLE, "当前用户不属于租户 " + target);
        }

        TenantSession.bind(userId, String.valueOf(target));
        return Result.success(TenantResponse.from(queryService.getTenant(target)));
    }

    private Tenant changeStatus(
            long id, ChangeTenantStatusCommand.TenantStatusAction action,
            ChangeTenantStatusRequest request) {
        // ⚠️ 一处实现：enable / disable / archive 三个端点共用这道判定 ——
        //    2026-10-22 实测「A 的所有者一个请求把 B 停用」正是缺了它。
        this.scopeGuard.requireAccessible(id);
        return commandService.changeStatus(
                id,
                new ChangeTenantStatusCommand(action, request.reason(), request.confirmed()),
                operatorResolver.resolve());
    }
}
