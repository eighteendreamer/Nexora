package com.nexora.iam.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_IAM 模块错误码。
 *
 * <p>对应 {@code 04-api-contract.md} §1.3 的全部 20 个错误码，并补充值对象
 * 构造校验与状态机所需的码。定义在本模块而非堆进 {@code Nexora_Core.ErrorCode}，
 * 避免平台通用错误码枚举被各业务模块持续污染
 * （AGENTS.md：不把 Common / Utils 变成业务垃圾桶）。
 *
 * <p>平台级通用码（{@code CONFIRMATION_REQUIRED}、{@code MODULE_DISABLED}、
 * {@code UNAUTHORIZED}、{@code FORBIDDEN}、{@code VALIDATION_ERROR} 等）
 * 复用 {@link com.nexora.core.common.exception.ErrorCode}，本枚举不重复定义。
 */
public enum IamErrorCode implements NexoraError {

    // ---------------------------------------------------------------- 用户

    /** 用户不存在。 */
    IAM_USER_NOT_FOUND("IAM_USER_NOT_FOUND", "用户不存在", HttpStatus.NOT_FOUND),

    /** 登录名已存在。 */
    IAM_USERNAME_DUPLICATED("IAM_USERNAME_DUPLICATED", "登录名已存在", HttpStatus.CONFLICT),

    /** 登录名格式不合法。 */
    IAM_USERNAME_INVALID("IAM_USERNAME_INVALID", "登录名格式不合法", HttpStatus.BAD_REQUEST),

    /** 登录名或密码错误。刻意不区分「用户不存在」与「密码错误」，避免泄露账号是否存在。 */
    IAM_INVALID_CREDENTIALS("IAM_INVALID_CREDENTIALS", "登录名或密码错误", HttpStatus.UNAUTHORIZED),

    /** 账号已禁用。 */
    IAM_USER_DISABLED("IAM_USER_DISABLED", "账号已禁用", HttpStatus.FORBIDDEN),

    /** 账号已锁定。 */
    IAM_USER_LOCKED("IAM_USER_LOCKED", "账号已锁定", HttpStatus.LOCKED),

    /** 密码不满足强度要求。 */
    IAM_PASSWORD_POLICY_VIOLATION(
            "IAM_PASSWORD_POLICY_VIOLATION", "密码不满足强度要求", HttpStatus.BAD_REQUEST),

    /** 原密码不正确。 */
    IAM_OLD_PASSWORD_MISMATCH("IAM_OLD_PASSWORD_MISMATCH", "原密码不正确", HttpStatus.BAD_REQUEST),

    // ---------------------------------------------------------------- 平台级跨租户供给

    /**
     * 目标租户不存在（平台级「在指定租户内建账号」时目标租户缺失）。
     *
     * <p>刻意与「权限不足」区分：调用方是平台管理员，权限没问题，
     * 问题在目标租户标识本身。若不显式报错，就会建出一个不属于任何租户的孤儿账号。
     */
    IAM_TARGET_TENANT_NOT_FOUND(
            "IAM_TARGET_TENANT_NOT_FOUND", "目标租户不存在", HttpStatus.NOT_FOUND),

    // ---------------------------------------------------------------- 角色

    /** 角色不存在。 */
    IAM_ROLE_NOT_FOUND("IAM_ROLE_NOT_FOUND", "角色不存在", HttpStatus.NOT_FOUND),

    /** 角色编码已存在。 */
    IAM_ROLE_CODE_DUPLICATED("IAM_ROLE_CODE_DUPLICATED", "角色编码已存在", HttpStatus.CONFLICT),

    /** 内置角色不可删除、不可改编码与作用域。 */
    IAM_ROLE_BUILT_IN_IMMUTABLE(
            "IAM_ROLE_BUILT_IN_IMMUTABLE",
            "内置角色不可删除或修改编码与作用域",
            HttpStatus.CONFLICT),

    /** 角色仍被用户引用，不可删除。 */
    IAM_ROLE_IN_USE("IAM_ROLE_IN_USE", "角色仍被用户引用，不可删除", HttpStatus.CONFLICT),

    /** 角色继承会成环。 */
    IAM_ROLE_INHERITANCE_CYCLE(
            "IAM_ROLE_INHERITANCE_CYCLE", "角色继承会成环", HttpStatus.CONFLICT),

    /** 作用域越权。 */
    IAM_ROLE_SCOPE_VIOLATION(
            "IAM_ROLE_SCOPE_VIOLATION", "作用域越权，超出允许范围", HttpStatus.BAD_REQUEST),

    IAM_ROLE_SCOPE_EXCEEDED(
            "IAM_ROLE_SCOPE_EXCEEDED", "不能创建或分配高于自己作用域的角色", HttpStatus.FORBIDDEN),

    IAM_USER_ROLE_ASSIGN_FAILED(
            "IAM_USER_ROLE_ASSIGN_FAILED", "创建用户时角色分配失败", HttpStatus.BAD_REQUEST),

    // ---------------------------------------------------------------- 权限与菜单

    /** 权限点未注册。 */
    IAM_PERMISSION_NOT_FOUND("IAM_PERMISSION_NOT_FOUND", "权限点未注册", HttpStatus.NOT_FOUND),

    /** 权限点超出该角色作用域允许范围。 */
    IAM_PERMISSION_SCOPE_VIOLATION(
            "IAM_PERMISSION_SCOPE_VIOLATION",
            "权限点超出该角色作用域允许范围",
            HttpStatus.BAD_REQUEST),

    /** 菜单不存在。 */
    IAM_MENU_NOT_FOUND("IAM_MENU_NOT_FOUND", "菜单不存在", HttpStatus.NOT_FOUND),

    // ---------------------------------------------------------------- 分配与数据范围

    /** 数据范围参数与类型不匹配。 */
    IAM_DATA_SCOPE_INVALID(
            "IAM_DATA_SCOPE_INVALID", "数据范围参数与类型不匹配", HttpStatus.BAD_REQUEST),

    /** 角色分配不存在。 */
    IAM_ASSIGNMENT_NOT_FOUND(
            "IAM_ASSIGNMENT_NOT_FOUND", "角色分配不存在", HttpStatus.NOT_FOUND),

    /** 同一作用域下该角色已授予。 */
    IAM_ASSIGNMENT_DUPLICATED(
            "IAM_ASSIGNMENT_DUPLICATED", "同一作用域下该角色已授予", HttpStatus.CONFLICT),

    // ---------------------------------------------------------------- 值对象与状态机

    /** 显示名不合法。 */
    IAM_DISPLAY_NAME_INVALID(
            "IAM_DISPLAY_NAME_INVALID", "显示名不合法", HttpStatus.BAD_REQUEST),

    /** 邮箱格式不合法。 */
    IAM_EMAIL_INVALID("IAM_EMAIL_INVALID", "邮箱格式不合法", HttpStatus.BAD_REQUEST),

    /** 手机号格式不合法。 */
    IAM_PHONE_INVALID("IAM_PHONE_INVALID", "手机号格式不合法", HttpStatus.BAD_REQUEST),

    /** 角色编码格式不合法。 */
    IAM_ROLE_CODE_INVALID("IAM_ROLE_CODE_INVALID", "角色编码格式不合法", HttpStatus.BAD_REQUEST),

    /** 角色名称不合法。 */
    IAM_ROLE_NAME_INVALID("IAM_ROLE_NAME_INVALID", "角色名称不合法", HttpStatus.BAD_REQUEST),

    /** 权限点编码格式不合法。 */
    IAM_PERMISSION_CODE_INVALID(
            "IAM_PERMISSION_CODE_INVALID", "权限点编码格式不合法", HttpStatus.BAD_REQUEST),

    /** 菜单编码格式不合法。 */
    IAM_MENU_CODE_INVALID("IAM_MENU_CODE_INVALID", "菜单编码格式不合法", HttpStatus.BAD_REQUEST),

    /** 密码散列格式不合法（必须带算法标识前缀）。 */
    IAM_PASSWORD_HASH_INVALID(
            "IAM_PASSWORD_HASH_INVALID", "密码散列格式不合法", HttpStatus.BAD_REQUEST),

    /** 当前状态不允许该操作。 */
    IAM_ILLEGAL_STATUS_TRANSITION(
            "IAM_ILLEGAL_STATUS_TRANSITION", "当前状态不允许该操作", HttpStatus.CONFLICT);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    IamErrorCode(String code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }

    @Override
    public HttpStatus httpStatus() {
        return httpStatus;
    }
}
