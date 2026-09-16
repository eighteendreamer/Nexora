package com.nexora.iam.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.iam.adapter.input.web.dto.AssignRoleRequest;
import com.nexora.iam.adapter.input.web.dto.UserRoleResponse;
import com.nexora.iam.application.RoleAssignmentCommandService;
import com.nexora.iam.application.RoleQueryService;
import com.nexora.iam.application.command.AssignRoleCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 角色分配接口（含数据范围）。
 *
 * <p>对应 {@code 04-api-contract.md} §6。数据范围挂在**分配**上而不是角色上：
 * 同一个 {@code ORG_ADMIN} 角色，A 企业的人可能只能看本部门、B 企业的人能看全企业。
 */
@Tag(name = "IAM 角色分配", description = "为用户授予与撤销角色，并配置数据范围")
@RestController
@RequestMapping("/api/v1/iam/users/{userId}/roles")
public class UserRoleController {

    private final RoleAssignmentCommandService commandService;
    private final RoleQueryService queryService;
    private final CurrentOperatorResolver operatorResolver;

    public UserRoleController(
            RoleAssignmentCommandService commandService,
            RoleQueryService queryService,
            CurrentOperatorResolver operatorResolver) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 查询用户的角色分配。
     *
     * @param userId      用户标识
     * @param httpRequest 原始请求
     * @return 分配列表
     */
    @Operation(summary = "查询用户的角色分配")
    @RequiresPermission("iam:user:view")
    @GetMapping
    public Result<List<UserRoleResponse>> list(
            @PathVariable long userId, HttpServletRequest httpRequest) {
        return Result.success(
                queryService
                        .listAssignments(WebSupport.resolveTenantId(httpRequest), userId)
                        .stream()
                        .map(UserRoleResponse::from)
                        .toList());
    }

    /**
     * 授予角色（含数据范围；授予 PLATFORM_ADMIN 为高危）。
     *
     * @param userId      用户标识
     * @param request     授予请求
     * @param httpRequest 原始请求
     * @return 新建的分配
     */
    @Operation(summary = "授予角色")
    @RequiresPermission("iam:role:assign")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<UserRoleResponse> assign(
            @PathVariable long userId,
            @Valid @RequestBody AssignRoleRequest request,
            HttpServletRequest httpRequest) {
        return Result.success(
                UserRoleResponse.from(
                        commandService.assign(
                                WebSupport.resolveTenantId(httpRequest),
                                userId,
                                new AssignRoleCommand(
                                        request.roleId(),
                                        request.scopeType(),
                                        request.scopeId(),
                                        request.dataScopeType(),
                                        request.dataScopeValue(),
                                        request.confirmed()),
                                operatorResolver.resolve())));
    }

    /**
     * 撤销角色分配。
     *
     * @param userId       用户标识
     * @param assignmentId 分配标识
     * @param httpRequest  原始请求
     * @return 空响应
     */
    @Operation(summary = "撤销角色分配")
    @RequiresPermission("iam:role:assign")
    @DeleteMapping("/{assignmentId}")
    public Result<Void> revoke(
            @PathVariable long userId,
            @PathVariable long assignmentId,
            HttpServletRequest httpRequest) {
        commandService.revoke(
                WebSupport.resolveTenantId(httpRequest), assignmentId, operatorResolver.resolve());
        return Result.success(null);
    }
}
