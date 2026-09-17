package com.nexora.tenant.adapter.input.web;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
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
import com.nexora.tenant.domain.repository.PageSlice;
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

    public TenantController(
            TenantCommandService commandService,
            TenantQueryService queryService,
            CurrentOperatorResolver operatorResolver) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.operatorResolver = operatorResolver;
    }

    // ------------------------------------------------------------ 生命周期

    /**
     * 创建租户。
     *
     * @param request 创建请求
     * @return 新建或既有的租户
     */
    @Operation(summary = "创建租户")
    @RequiresPermission("tenant:create")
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
    @RequiresPermission("tenant:disable")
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
    @RequiresPermission("tenant:disable")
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
    @RequiresPermission("tenant:archive")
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

        TenantContext.set(String.valueOf(target));
        return Result.success(TenantResponse.from(queryService.getTenant(target)));
    }

    private Tenant changeStatus(
            long id, ChangeTenantStatusCommand.TenantStatusAction action,
            ChangeTenantStatusRequest request) {
        return commandService.changeStatus(
                id,
                new ChangeTenantStatusCommand(action, request.reason(), request.confirmed()),
                operatorResolver.resolve());
    }
}
