package com.nexora.iam.adapter.input.web;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.iam.adapter.input.web.dto.CreateUserRequest;
import com.nexora.iam.adapter.input.web.dto.DisableUserRequest;
import com.nexora.iam.adapter.input.web.dto.ResetPasswordRequest;
import com.nexora.iam.adapter.input.web.dto.UpdateUserRequest;
import com.nexora.iam.adapter.input.web.dto.UserResponse;
import com.nexora.iam.application.UserCommandService;
import com.nexora.iam.application.UserQueryService;
import com.nexora.iam.application.command.CreateUserCommand;
import com.nexora.iam.application.command.DisableUserCommand;
import com.nexora.iam.application.command.ResetPasswordCommand;
import com.nexora.iam.application.command.UpdateUserCommand;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.UserStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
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
 * 用户账号接口。
 *
 * <p>对应 {@code 04-api-contract.md} §3。**所有响应都不含密码散列。**
 */
@Tag(name = "IAM 用户", description = "用户账号的创建、修改与状态管理")
@RestController
@RequestMapping("/api/v1/iam/users")
public class UserController {

    private final UserCommandService commandService;
    private final UserQueryService queryService;
    private final CurrentOperatorResolver operatorResolver;

    public UserController(
            UserCommandService commandService,
            UserQueryService queryService,
            CurrentOperatorResolver operatorResolver) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 分页查询用户。
     *
     * @param status      状态筛选
     * @param keyword     关键字，匹配登录名或显示名
     * @param page        页码
     * @param pageSize    每页条数
     * @param httpRequest 原始请求
     * @return 分页结果
     */
    @Operation(summary = "分页查询用户")
    @RequiresPermission("iam:user:view")
    @GetMapping
    public Result<PageResult<UserResponse>> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize,
            HttpServletRequest httpRequest) {
        long tenantId = WebSupport.resolveTenantId(httpRequest);
        UserStatus filter =
                status == null || status.isBlank() ? null : UserStatus.valueOf(status);
        PageSlice<User> slice =
                queryService.pageUsers(tenantId, filter, keyword, page, pageSize);
        return Result.success(
                PageResult.of(
                        slice.items().stream().map(UserResponse::from).toList(),
                        slice.pageNumber(),
                        slice.pageSize(),
                        slice.total()));
    }

    /**
     * 查询用户详情。
     *
     * @param userId      用户标识
     * @param httpRequest 原始请求
     * @return 用户详情
     */
    @Operation(summary = "查询用户详情")
    @RequiresPermission("iam:user:view")
    @GetMapping("/{userId}")
    public Result<UserResponse> detail(
            @PathVariable long userId, HttpServletRequest httpRequest) {
        return Result.success(
                UserResponse.from(
                        queryService.getUser(WebSupport.resolveTenantId(httpRequest), userId)));
    }

    /**
     * 创建用户。
     *
     * @param request     创建请求
     * @param httpRequest 原始请求
     * @return 新建用户
     */
    @Operation(summary = "创建用户")
    @RequiresPermission("iam:user:manage")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<UserResponse> create(
            @Valid @RequestBody CreateUserRequest request, HttpServletRequest httpRequest) {
        User user =
                commandService.createUser(
                        WebSupport.resolveTenantId(httpRequest),
                        new CreateUserCommand(
                                request.username(),
                                request.displayName(),
                                request.password(),
                                request.email(),
                                request.phone()),
                        operatorResolver.resolve());
        return Result.success(UserResponse.from(user));
    }

    /**
     * 修改用户。
     *
     * @param userId      用户标识
     * @param request     修改请求
     * @param httpRequest 原始请求
     * @return 修改后的用户
     */
    @Operation(summary = "修改用户")
    @RequiresPermission("iam:user:manage")
    @PatchMapping("/{userId}")
    public Result<UserResponse> update(
            @PathVariable long userId,
            @Valid @RequestBody UpdateUserRequest request,
            HttpServletRequest httpRequest) {
        User user =
                commandService.updateUser(
                        WebSupport.resolveTenantId(httpRequest),
                        userId,
                        new UpdateUserCommand(
                                request.displayName(), request.email(), request.phone()),
                        operatorResolver.resolve());
        return Result.success(UserResponse.from(user));
    }

    /**
     * 禁用用户（高危，需二次确认）。
     *
     * @param userId      用户标识
     * @param request     禁用请求
     * @param httpRequest 原始请求
     * @return 禁用后的用户
     */
    @Operation(summary = "禁用用户")
    @RequiresPermission("iam:user:manage")
    @PostMapping("/{userId}/disable")
    public Result<UserResponse> disable(
            @PathVariable long userId,
            @Valid @RequestBody DisableUserRequest request,
            HttpServletRequest httpRequest) {
        User user =
                commandService.disableUser(
                        WebSupport.resolveTenantId(httpRequest),
                        userId,
                        new DisableUserCommand(request.reason(), request.confirmed()),
                        operatorResolver.resolve());
        return Result.success(UserResponse.from(user));
    }

    /**
     * 启用用户。
     *
     * @param userId      用户标识
     * @param httpRequest 原始请求
     * @return 启用后的用户
     */
    @Operation(summary = "启用用户")
    @RequiresPermission("iam:user:manage")
    @PostMapping("/{userId}/enable")
    public Result<UserResponse> enable(
            @PathVariable long userId, HttpServletRequest httpRequest) {
        return Result.success(
                UserResponse.from(
                        commandService.enableUser(
                                WebSupport.resolveTenantId(httpRequest),
                                userId,
                                operatorResolver.resolve())));
    }

    /**
     * 解锁用户。
     *
     * @param userId      用户标识
     * @param httpRequest 原始请求
     * @return 解锁后的用户
     */
    @Operation(summary = "解锁用户")
    @RequiresPermission("iam:user:manage")
    @PostMapping("/{userId}/unlock")
    public Result<UserResponse> unlock(
            @PathVariable long userId, HttpServletRequest httpRequest) {
        return Result.success(
                UserResponse.from(
                        commandService.unlockUser(
                                WebSupport.resolveTenantId(httpRequest),
                                userId,
                                operatorResolver.resolve())));
    }

    /**
     * 重置他人密码（高危，需二次确认）。
     *
     * @param userId      用户标识
     * @param request     重置请求
     * @param httpRequest 原始请求
     * @return 目标用户（不含任何密码材料）
     */
    @Operation(summary = "重置他人密码")
    @RequiresPermission("iam:user:reset-password")
    @PostMapping("/{userId}/reset-password")
    public Result<UserResponse> resetPassword(
            @PathVariable long userId,
            @Valid @RequestBody ResetPasswordRequest request,
            HttpServletRequest httpRequest) {
        User user =
                commandService.resetPassword(
                        WebSupport.resolveTenantId(httpRequest),
                        userId,
                        new ResetPasswordCommand(request.newPassword(), request.confirmed()),
                        operatorResolver.resolve());
        return Result.success(UserResponse.from(user));
    }
}
