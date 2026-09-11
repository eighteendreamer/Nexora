package com.nexora.tenant.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Tenant 模块错误码。
 *
 * <p>对应 {@code 04-api-contract.md} §1.3。定义在本模块而非堆进
 * {@code Nexora_Core.ErrorCode}，避免平台通用错误码枚举被各业务模块持续污染
 * （AGENTS.md：不把 Common / Utils 变成业务垃圾桶）。
 */
public enum TenantErrorCode implements NexoraError {

    /** 租户不存在。 */
    TENANT_NOT_FOUND("TENANT_NOT_FOUND", "租户不存在", HttpStatus.NOT_FOUND),

    /** 租户编码格式不合法。 */
    TENANT_CODE_INVALID("TENANT_CODE_INVALID", "租户编码格式不合法", HttpStatus.BAD_REQUEST),

    /** 租户编码已被占用。 */
    TENANT_CODE_DUPLICATED("TENANT_CODE_DUPLICATED", "租户编码已存在", HttpStatus.CONFLICT),

    /** 租户名称不合法。 */
    TENANT_NAME_INVALID("TENANT_NAME_INVALID", "租户名称不合法", HttpStatus.BAD_REQUEST),

    /** 租户已归档，归档为终态。 */
    TENANT_ARCHIVED("TENANT_ARCHIVED", "租户已归档，不可再变更", HttpStatus.CONFLICT),

    /** 租户已过期。 */
    TENANT_EXPIRED("TENANT_EXPIRED", "租户已过期", HttpStatus.FORBIDDEN),

    /** 当前用户不属于该租户。 */
    TENANT_NOT_ACCESSIBLE("TENANT_NOT_ACCESSIBLE", "当前用户不属于该租户", HttpStatus.FORBIDDEN),

    /** 不可移除租户的最后一个所有者。 */
    TENANT_LAST_OWNER("TENANT_LAST_OWNER", "不可移除租户的最后一个所有者", HttpStatus.CONFLICT),

    /** 该用户已是租户成员。 */
    TENANT_MEMBER_DUPLICATED("TENANT_MEMBER_DUPLICATED", "该用户已是租户成员", HttpStatus.CONFLICT),

    /** 租户成员不存在。 */
    TENANT_MEMBER_NOT_FOUND("TENANT_MEMBER_NOT_FOUND", "租户成员不存在", HttpStatus.NOT_FOUND),

    /** 配置键格式不合法。 */
    SETTING_KEY_INVALID("SETTING_KEY_INVALID", "配置键格式不合法", HttpStatus.BAD_REQUEST),

    /** 配置值与声明类型不符。 */
    SETTING_VALUE_TYPE_MISMATCH(
            "SETTING_VALUE_TYPE_MISMATCH", "配置值与声明类型不符", HttpStatus.BAD_REQUEST),

    /** 配置项不存在。 */
    SETTING_NOT_FOUND("SETTING_NOT_FOUND", "配置项不存在", HttpStatus.NOT_FOUND),

    /** 功能开关标识格式不合法。 */
    FEATURE_KEY_INVALID("FEATURE_KEY_INVALID", "功能开关标识格式不合法", HttpStatus.BAD_REQUEST),

    /** 功能开关不存在。 */
    FEATURE_NOT_FOUND("FEATURE_NOT_FOUND", "功能开关不存在", HttpStatus.NOT_FOUND),

    /** 当前状态不允许该操作。 */
    ILLEGAL_STATUS_TRANSITION("ILLEGAL_STATUS_TRANSITION", "当前租户状态不允许该操作", HttpStatus.CONFLICT),

    /** 高危操作缺少二次确认。 */
    CONFIRMATION_REQUIRED("CONFIRMATION_REQUIRED", "高危操作需要二次确认", HttpStatus.PRECONDITION_REQUIRED);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    TenantErrorCode(String code, String message, HttpStatus httpStatus) {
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
