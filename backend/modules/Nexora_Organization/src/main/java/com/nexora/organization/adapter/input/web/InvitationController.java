package com.nexora.organization.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.organization.adapter.input.web.dto.AcceptInvitationRequest;
import com.nexora.organization.adapter.input.web.dto.InvitationCreatedResponse;
import com.nexora.organization.adapter.input.web.dto.InvitationResponse;
import com.nexora.organization.adapter.input.web.dto.SendInvitationRequest;
import com.nexora.organization.application.InvitationCommandService;
import com.nexora.organization.application.EmployeeQueryService;
import com.nexora.organization.application.command.AcceptInvitationCommand;
import com.nexora.organization.application.command.SendInvitationCommand;
import com.nexora.organization.domain.model.InvitationStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 邀请加入企业接口。
 *
 * <p>对应 {@code 04-api-contract.md} 第 7 节。本控制器刻意<strong>不</strong>加类级
 * {@code @RequestMapping}：接受邀请的接口不在 {@code /organizations} 前缀下
 * （设计决策 D28）——接受邀请时用户尚未归属任何企业，不应要求他先知道企业标识，
 * 由令牌本身确定企业。
 *
 * <p>因此本类的方法路径是完整的绝对路径，两种前缀各自显式声明。
 */
@Tag(name = "企业邀请", description = "邀请加入企业")
@RestController
public class InvitationController {

    private final InvitationCommandService commandService;
    private final EmployeeQueryService queryService;
    private final CurrentOperatorResolver operatorResolver;

    public InvitationController(
            InvitationCommandService commandService,
            EmployeeQueryService queryService,
            CurrentOperatorResolver operatorResolver) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 发出邀请。{@code employeeId} 可空——允许先邀请再补档案。
     *
     * <p>令牌只在本次响应中返回一次，不提供查询接口（设计决策 D27）。
     *
     * @param organizationId 企业标识
     * @param request        邀请请求
     * @return 含令牌的邀请响应
     */
    @Operation(summary = "发出邀请")
    @RequiresPermission("organization:invitation:manage")
    @PostMapping("/api/v1/organizations/{organizationId}/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    public Result<InvitationCreatedResponse> send(
            @PathVariable long organizationId,
            @Valid @RequestBody SendInvitationRequest request) {
        return Result.success(InvitationCreatedResponse.from(commandService.sendInvitation(
                TenantContext.requireId(),
                organizationId,
                new SendInvitationCommand(
                        request.email(), request.employeeId(), request.expiresInDays()),
                operatorResolver.resolve())));
    }

    /**
     * 查询邀请列表。响应不含令牌。
     *
     * @param organizationId 企业标识
     * @param status         状态筛选
     * @return 邀请列表
     */
    @Operation(summary = "查询邀请列表")
    @RequiresPermission("organization:invitation:manage")
    @GetMapping("/api/v1/organizations/{organizationId}/invitations")
    public Result<List<InvitationResponse>> list(
            @PathVariable long organizationId,
            @RequestParam(required = false) String status) {

        InvitationStatus statusFilter = (status == null || status.isBlank())
                ? null
                : InvitationStatus.valueOf(status);
        return Result.success(queryService
                .listInvitations(TenantContext.requireId(), organizationId, statusFilter).stream()
                .map(InvitationResponse::from)
                .toList());
    }

    /**
     * 撤销邀请。
     *
     * @param organizationId 企业标识
     * @param invitationId   邀请标识
     * @return 撤销后的邀请
     */
    @Operation(summary = "撤销邀请")
    @RequiresPermission("organization:invitation:manage")
    @PostMapping("/api/v1/organizations/{organizationId}/invitations/{invitationId}/revoke")
    public Result<InvitationResponse> revoke(
            @PathVariable long organizationId, @PathVariable long invitationId) {
        return Result.success(InvitationResponse.from(commandService.revokeInvitation(
                TenantContext.requireId(),
                organizationId,
                invitationId,
                operatorResolver.resolve())));
    }

    /**
     * 接受邀请。仅需登录，不需要企业内权限——用户此时尚未归属任何企业。
     *
     * <p>副作用：员工状态 {@code PENDING -> ACTIVE} 并回填 {@code user_id}。
     *
     * @param token   邀请令牌
     * @param request 接受请求，携带账号标识
     * @return 接受后的邀请
     */
    @Operation(summary = "接受邀请")
    @PostMapping("/api/v1/invitations/{token}/accept")
    public Result<InvitationResponse> accept(
            @PathVariable String token, @Valid @RequestBody AcceptInvitationRequest request) {
        return Result.success(InvitationResponse.from(commandService.acceptInvitation(
                new AcceptInvitationCommand(token, request.userId()),
                operatorResolver.resolve())));
    }
}
