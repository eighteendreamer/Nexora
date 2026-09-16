package com.nexora.iam.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.iam.adapter.input.web.dto.ChangePasswordRequest;
import com.nexora.iam.adapter.input.web.dto.CurrentUserResponse;
import com.nexora.iam.adapter.input.web.dto.LoginRequest;
import com.nexora.iam.adapter.input.web.dto.LoginResponse;
import com.nexora.iam.adapter.input.web.dto.MenuNodeResponse;
import com.nexora.iam.adapter.input.web.dto.RoleBriefResponse;
import com.nexora.iam.adapter.input.web.dto.UserBriefResponse;
import com.nexora.iam.adapter.input.web.dto.UserProfileResponse;
import com.nexora.iam.application.AuthCommandService;
import com.nexora.iam.application.AuthQueryService;
import com.nexora.iam.application.command.ChangeOwnPasswordCommand;
import com.nexora.iam.application.command.LoginCommand;
import com.nexora.iam.application.query.CurrentUserProfile;
import com.nexora.iam.application.query.LoginResult;
import com.nexora.iam.application.query.MenuTreeNode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口。
 *
 * <p>对应 {@code 04-api-contract.md} §2。除登录外均需登录态，故不标注
 * {@code @RequiresPermission}——「已登录」由 {@link WebSupport#currentUserId()} 强制。
 */
@Tag(name = "IAM 认证", description = "登录、登出、当前用户与自助改密")
@RestController
@RequestMapping("/api/v1/iam/auth")
public class AuthController {

    private final AuthCommandService authCommandService;
    private final AuthQueryService authQueryService;
    private final CurrentOperatorResolver operatorResolver;

    public AuthController(
            AuthCommandService authCommandService,
            AuthQueryService authQueryService,
            CurrentOperatorResolver operatorResolver) {
        this.authCommandService = authCommandService;
        this.authQueryService = authQueryService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 登录。
     *
     * @param request     登录请求
     * @param httpRequest 原始请求，用于解析租户标识
     * @return 令牌与身份信息
     */
    @Operation(summary = "登录")
    @PostMapping("/login")
    public Result<LoginResponse> login(
            @Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        long tenantId = WebSupport.resolveTenantId(httpRequest);
        LoginResult result =
                authCommandService.login(
                        tenantId, new LoginCommand(request.username(), request.password()));
        return Result.success(
                new LoginResponse(
                        result.token(),
                        result.tokenName(),
                        result.expiresIn(),
                        new UserBriefResponse(
                                result.user().getId(),
                                result.user().getUsername().value(),
                                result.user().getDisplayName().value()),
                        result.roleCodes(),
                        List.copyOf(result.permissions())));
    }

    /**
     * 登出。
     *
     * @param httpRequest 原始请求
     * @return 空响应
     */
    @Operation(summary = "登出")
    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest httpRequest) {
        authCommandService.logout(
                WebSupport.resolveTenantId(httpRequest), operatorResolver.resolve());
        return Result.success(null);
    }

    /**
     * 当前用户（身份 + 权限 + 可见菜单）。
     *
     * @param httpRequest 原始请求
     * @return 当前用户档案
     */
    @Operation(summary = "当前用户")
    @GetMapping("/me")
    public Result<CurrentUserResponse> me(HttpServletRequest httpRequest) {
        CurrentUserProfile profile =
                authQueryService.currentProfile(
                        WebSupport.resolveTenantId(httpRequest), WebSupport.currentUserId());
        return Result.success(
                new CurrentUserResponse(
                        UserProfileResponse.from(profile.user()),
                        profile.roles().stream().map(RoleBriefResponse::from).toList(),
                        List.copyOf(profile.permissions()),
                        profile.menus().stream().map(AuthController::toMenuNode).toList()));
    }

    /**
     * 自助改密。
     *
     * @param request     改密请求
     * @param httpRequest 原始请求
     * @return 空响应
     */
    @Operation(summary = "自助改密")
    @PostMapping("/password")
    public Result<Void> changePassword(
            @Valid @RequestBody ChangePasswordRequest request, HttpServletRequest httpRequest) {
        authCommandService.changeOwnPassword(
                WebSupport.resolveTenantId(httpRequest),
                WebSupport.currentUserId(),
                new ChangeOwnPasswordCommand(request.oldPassword(), request.newPassword()));
        return Result.success(null);
    }

    private static MenuNodeResponse toMenuNode(MenuTreeNode node) {
        return new MenuNodeResponse(
                node.code(),
                node.name(),
                node.path(),
                node.children().stream().map(AuthController::toMenuNode).toList());
    }
}
