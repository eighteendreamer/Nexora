package com.nexora.iam.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.iam.adapter.input.web.dto.CreatePlatformTenantUserRequest;
import com.nexora.iam.adapter.input.web.dto.UserResponse;
import com.nexora.iam.application.PlatformTenantUserProvisioningService;
import com.nexora.iam.application.command.ProvisionPlatformTenantUserCommand;
import com.nexora.iam.domain.model.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 平台级 IAM 接口（跨租户）。
 *
 * <p>对应 {@code docs/OPEN-DECISIONS.md} O-21 <strong>方案 A</strong>，
 * 当前实现按该方案落地，<strong>待项目方确认</strong>。若最终选择方案 B
 * （建租户时一并建 owner）或 C（明确由外部系统开户），本接口应按 O-21 记录的
 * 处置方式处理（B 下退化为平台运维补齐工具或删除，C 下删除并改为实施文档依赖说明）。
 *
 * <p><strong>为什么是独立路径而不是给 {@code POST /api/v1/iam/users} 加 tenantId 参数</strong>：
 * 照搬 M05 的先例（{@code Nexora_Audit/04-api-contract.md} §3、
 * {@code AuditLogController#platformLogs}）——一旦现有接口接受 {@code tenantId}，
 * 权限校验就必须在每个调用点判断「这个 tenantId 是不是他自己的」，
 * 而这个判断只要漏一处就是跨租户越权，且<strong>不会报错</strong>。
 *
 * <p><strong>调用上下文是平台租户</strong>：请求带 {@code X-Tenant-Id: 0}，
 * 目标租户由路径给出。权限点 {@code iam:platform:manage} 只在平台租户内
 * 被 {@code PLATFORM_ADMIN} 持有，因此这个接口天然无法被任何租户内的角色调用。
 */
@Tag(name = "IAM 平台级", description = "跨租户的平台级账号供给（仅平台管理员）")
@RestController
@RequestMapping("/api/v1/iam")
public class PlatformUserController {

    private final PlatformTenantUserProvisioningService provisioningService;
    private final CurrentOperatorResolver operatorResolver;

    public PlatformUserController(
            PlatformTenantUserProvisioningService provisioningService,
            CurrentOperatorResolver operatorResolver) {
        this.provisioningService = provisioningService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 在指定租户内创建账号，并按需授予该租户内的角色（跨租户高危操作）。
     *
     * <p>这是打通「租户开通 → 可被使用」这条链路的入口：平台管理员建完租户后，
     * 用本接口在该租户内建出第一个账号并授予 {@code TENANT_OWNER}，
     * 该账号即可登录并在租户内完成后续配置。
     *
     * @param tenantId 目标租户标识
     * @param request  建号请求（含初始密码、待授角色与二次确认位）
     * @return 新建账号（不含任何密码材料）
     */
    @Operation(summary = "在指定租户内创建账号（平台级）")
    @RequiresPermission("iam:platform:manage")
    @PostMapping("/platform/tenants/{tenantId}/users")
    @ResponseStatus(HttpStatus.CREATED)
    public Result<UserResponse> create(
            @PathVariable long tenantId,
            @Valid @RequestBody CreatePlatformTenantUserRequest request) {
        User user = provisioningService.provision(
                tenantId,
                new ProvisionPlatformTenantUserCommand(
                        request.username(),
                        request.displayName(),
                        request.password(),
                        request.email(),
                        request.phone(),
                        request.roleCodes(),
                        Boolean.TRUE.equals(request.confirmed())),
                operatorResolver.resolve());
        return Result.success(UserResponse.from(user));
    }
}
