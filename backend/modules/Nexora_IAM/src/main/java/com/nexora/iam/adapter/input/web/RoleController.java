package com.nexora.iam.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.iam.adapter.input.web.dto.CreateRoleRequest;
import com.nexora.iam.adapter.input.web.dto.ReplaceRoleMenusRequest;
import com.nexora.iam.adapter.input.web.dto.ReplaceRolePermissionsRequest;
import com.nexora.iam.adapter.input.web.dto.RoleDetailResponse;
import com.nexora.iam.adapter.input.web.dto.RoleResponse;
import com.nexora.iam.adapter.input.web.dto.UpdateRoleRequest;
import com.nexora.iam.application.RoleCommandService;
import com.nexora.iam.application.RoleQueryService;
import com.nexora.iam.application.command.CreateRoleCommand;
import com.nexora.iam.application.command.DeleteRoleCommand;
import com.nexora.iam.application.command.ReplaceRoleMenusCommand;
import com.nexora.iam.application.command.ReplaceRolePermissionsCommand;
import com.nexora.iam.application.command.UpdateRoleCommand;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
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
 * 角色接口。
 *
 * <p>对应 {@code 04-api-contract.md} §4。权限点与菜单的配置都是**全量替换**语义。
 */
@Tag(name = "IAM 角色", description = "角色定义、权限点与菜单配置、角色继承")
@RestController
@RequestMapping("/api/v1/iam/roles")
public class RoleController {

    private final RoleCommandService commandService;
    private final RoleQueryService queryService;
    private final CurrentOperatorResolver operatorResolver;

    public RoleController(
            RoleCommandService commandService,
            RoleQueryService queryService,
            CurrentOperatorResolver operatorResolver) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 查询角色列表。
     *
     * @param scope       作用域筛选
     * @param httpRequest 原始请求
     * @return 角色列表
     */
    @Operation(summary = "查询角色列表")
    @RequiresPermission("iam:role:view")
    @GetMapping
    public Result<List<RoleResponse>> list(
            @RequestParam(required = false) String scope, HttpServletRequest httpRequest) {
        RoleScope scopeFilter = scope == null || scope.isBlank() ? null : RoleScope.valueOf(scope);
        return Result.success(
                queryService
                        .listRoles(WebSupport.resolveTenantId(httpRequest), scopeFilter)
                        .stream()
                        .map(RoleResponse::from)
                        .toList());
    }

    /**
     * 查询角色详情。
     *
     * @param roleId      角色标识
     * @param httpRequest 原始请求
     * @return 角色详情
     */
    @Operation(summary = "查询角色详情")
    @RequiresPermission("iam:role:view")
    @GetMapping("/{roleId}")
    public Result<RoleDetailResponse> detail(
            @PathVariable long roleId, HttpServletRequest httpRequest) {
        return Result.success(
                RoleDetailResponse.from(
                        queryService.getRoleDetail(
                                WebSupport.resolveTenantId(httpRequest), roleId)));
    }

    /**
     * 创建角色。
     *
     * @param request     创建请求
     * @param httpRequest 原始请求
     * @return 新建角色
     */
    @Operation(summary = "创建角色")
    @RequiresPermission("iam:role:manage")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<RoleResponse> create(
            @Valid @RequestBody CreateRoleRequest request, HttpServletRequest httpRequest) {
        Role role =
                commandService.createRole(
                        WebSupport.resolveTenantId(httpRequest),
                        new CreateRoleCommand(
                                request.code(),
                                request.name(),
                                request.scope(),
                                request.description()),
                        operatorResolver.resolve());
        return Result.success(RoleResponse.from(role));
    }

    /**
     * 修改角色。
     *
     * @param roleId      角色标识
     * @param request     修改请求
     * @param httpRequest 原始请求
     * @return 修改后的角色
     */
    @Operation(summary = "修改角色")
    @RequiresPermission("iam:role:manage")
    @PatchMapping("/{roleId}")
    public Result<RoleResponse> update(
            @PathVariable long roleId,
            @Valid @RequestBody UpdateRoleRequest request,
            HttpServletRequest httpRequest) {
        Role role =
                commandService.updateRole(
                        WebSupport.resolveTenantId(httpRequest),
                        roleId,
                        new UpdateRoleCommand(request.name(), request.description()),
                        operatorResolver.resolve());
        return Result.success(RoleResponse.from(role));
    }

    /**
     * 删除角色（高危，需二次确认）。
     *
     * @param roleId      角色标识
     * @param confirmed   是否已二次确认
     * @param httpRequest 原始请求
     * @return 空响应
     */
    @Operation(summary = "删除角色")
    @RequiresPermission("iam:role:manage")
    @DeleteMapping("/{roleId}")
    public Result<Void> delete(
            @PathVariable long roleId,
            @RequestParam(defaultValue = "false") boolean confirmed,
            HttpServletRequest httpRequest) {
        commandService.deleteRole(
                WebSupport.resolveTenantId(httpRequest),
                roleId,
                new DeleteRoleCommand(confirmed),
                operatorResolver.resolve());
        return Result.success(null);
    }

    /**
     * 替换角色权限点（全量替换，高危）。
     *
     * @param roleId      角色标识
     * @param request     替换请求
     * @param httpRequest 原始请求
     * @return 空响应
     */
    @Operation(summary = "替换角色权限点")
    @RequiresPermission("iam:role:manage")
    @PutMapping("/{roleId}/permissions")
    public Result<Void> replacePermissions(
            @PathVariable long roleId,
            @Valid @RequestBody ReplaceRolePermissionsRequest request,
            HttpServletRequest httpRequest) {
        commandService.replacePermissions(
                WebSupport.resolveTenantId(httpRequest),
                roleId,
                new ReplaceRolePermissionsCommand(request.permissions(), request.confirmed()),
                operatorResolver.resolve());
        return Result.success(null);
    }

    /**
     * 替换角色菜单可见性（全量替换）。
     *
     * <p>提交的是菜单编码，编码取自 M04 的
     * {@code GET /api/v1/system/menus/tree}（决策 D1）。
     *
     * @param roleId      角色标识
     * @param request     替换请求
     * @param httpRequest 原始请求
     * @return 空响应
     */
    @Operation(summary = "替换角色菜单")
    @RequiresPermission("iam:role:manage")
    @PutMapping("/{roleId}/menus")
    public Result<Void> replaceMenus(
            @PathVariable long roleId,
            @Valid @RequestBody ReplaceRoleMenusRequest request,
            HttpServletRequest httpRequest) {
        commandService.replaceMenus(
                WebSupport.resolveTenantId(httpRequest),
                roleId,
                new ReplaceRoleMenusCommand(request.menuCodes()),
                operatorResolver.resolve());
        return Result.success(null);
    }

    /**
     * 建立角色继承。
     *
     * @param roleId       子角色标识
     * @param parentRoleId 父角色标识
     * @param httpRequest  原始请求
     * @return 空响应
     */
    @Operation(summary = "建立角色继承")
    @RequiresPermission("iam:role:manage")
    @PostMapping("/{roleId}/inherit/{parentRoleId}")
    public Result<Void> addInheritance(
            @PathVariable long roleId,
            @PathVariable long parentRoleId,
            HttpServletRequest httpRequest) {
        commandService.addInheritance(
                WebSupport.resolveTenantId(httpRequest),
                roleId,
                parentRoleId,
                operatorResolver.resolve());
        return Result.success(null);
    }

    /**
     * 解除角色继承。
     *
     * @param roleId       子角色标识
     * @param parentRoleId 父角色标识
     * @param httpRequest  原始请求
     * @return 空响应
     */
    @Operation(summary = "解除角色继承")
    @RequiresPermission("iam:role:manage")
    @DeleteMapping("/{roleId}/inherit/{parentRoleId}")
    public Result<Void> removeInheritance(
            @PathVariable long roleId,
            @PathVariable long parentRoleId,
            HttpServletRequest httpRequest) {
        commandService.removeInheritance(
                WebSupport.resolveTenantId(httpRequest),
                roleId,
                parentRoleId,
                operatorResolver.resolve());
        return Result.success(null);
    }
}
