package com.nexora.tenant.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.tenant.adapter.input.web.dto.AddMemberRequest;
import com.nexora.tenant.adapter.input.web.dto.MemberResponse;
import com.nexora.tenant.adapter.input.web.dto.UpdateMemberRequest;
import com.nexora.tenant.application.TenantCommandService;
import com.nexora.tenant.application.TenantQueryService;
import com.nexora.tenant.application.command.AddTenantMemberCommand;
import com.nexora.tenant.application.command.RemoveTenantMemberCommand;
import com.nexora.tenant.application.command.UpdateTenantMemberCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 租户成员接口。
 *
 * <p>对应 {@code 04-api-contract.md} 第 5 节。
 */
@Tag(name = "租户成员", description = "租户成员管理")
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/members")
public class TenantMemberController {

    private final TenantCommandService commandService;
    private final TenantQueryService queryService;
    private final CurrentOperatorResolver operatorResolver;
    private final TenantScopeGuard scopeGuard;

    public TenantMemberController(
            TenantCommandService commandService,
            TenantQueryService queryService,
            CurrentOperatorResolver operatorResolver,
            TenantScopeGuard scopeGuard) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.operatorResolver = operatorResolver;
        this.scopeGuard = scopeGuard;
    }

    /**
     * 查询租户成员。
     *
     * @param tenantId 租户标识
     * @return 生效中的成员列表
     */
    @Operation(summary = "查询租户成员")
    @RequiresPermission("tenant:member:view")
    @GetMapping
    public Result<List<MemberResponse>> list(@PathVariable long tenantId) {
        scopeGuard.requireAccessible(tenantId);
        return Result.success(queryService.listMembers(tenantId).stream()
                .map(MemberResponse::from)
                .toList());
    }

    /**
     * 添加租户成员。
     *
     * @param tenantId 租户标识
     * @param request  添加请求
     * @return 成员
     */
    @Operation(summary = "添加租户成员")
    @RequiresPermission("tenant:member:invite")
    @PostMapping
    public Result<MemberResponse> add(
            @PathVariable long tenantId, @Valid @RequestBody AddMemberRequest request) {
        scopeGuard.requireAccessible(tenantId);
        return Result.success(MemberResponse.from(commandService.addMember(
                tenantId,
                new AddTenantMemberCommand(request.userId(), request.memberType()),
                operatorResolver.resolve())));
    }

    /**
     * 修改成员类型。降级最后一个所有者会被拒绝。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @param request  修改请求
     * @return 成员
     */
    @Operation(summary = "修改租户成员类型")
    @RequiresPermission("tenant:member:manage")
    @PatchMapping("/{userId}")
    public Result<MemberResponse> updateType(
            @PathVariable long tenantId,
            @PathVariable String userId,
            @Valid @RequestBody UpdateMemberRequest request) {
        scopeGuard.requireAccessible(tenantId);
        return Result.success(MemberResponse.from(commandService.updateMemberType(
                tenantId,
                userId,
                new UpdateTenantMemberCommand(request.memberType()),
                operatorResolver.resolve())));
    }

    /**
     * 移除租户成员。移除最后一个所有者会被拒绝。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @param reason   移除原因
     * @return 无数据成功响应
     */
    @Operation(summary = "移除租户成员")
    @RequiresPermission("tenant:member:manage")
    @DeleteMapping("/{userId}")
    public Result<Void> remove(
            @PathVariable long tenantId,
            @PathVariable String userId,
            @RequestParam(defaultValue = "") String reason) {
        scopeGuard.requireAccessible(tenantId);
        commandService.removeMember(
                tenantId, userId, new RemoveTenantMemberCommand(reason), operatorResolver.resolve());
        return Result.success();
    }
}
