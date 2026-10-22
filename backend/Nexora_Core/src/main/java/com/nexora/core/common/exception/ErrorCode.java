package com.nexora.core.common.exception;

import org.springframework.http.HttpStatus;

/**
 * 平台级通用错误码。
 *
 * <p>与实施文档 §45「API 返回规范」对应：响应体中的 {@code code} 取自错误码，
 * 成功统一为 {@code SUCCESS}，不返回裸 HTTP 状态码语义给前端。
 *
 * <p><strong>只放跨模块通用的错误码。</strong>业务模块自己的错误码应各自定义
 * 实现 {@link NexoraError} 的枚举（例如 {@code TenantErrorCode}），
 * 不要往这里堆（AGENTS.md：不把 Common 变成业务垃圾桶）。
 */
public enum ErrorCode implements NexoraError {

    /** 成功。 */
    SUCCESS("SUCCESS", "success", HttpStatus.OK),

    /** 请求本身不合法（语义层面）。 */
    BAD_REQUEST("BAD_REQUEST", "请求参数不合法", HttpStatus.BAD_REQUEST),

    /** 参数校验失败（Jakarta Validation）。 */
    VALIDATION_ERROR("VALIDATION_ERROR", "参数校验失败", HttpStatus.BAD_REQUEST),

    /** 未登录或登录态失效。 */
    UNAUTHORIZED("UNAUTHORIZED", "未登录或登录已失效", HttpStatus.UNAUTHORIZED),

    /** 已登录但无操作权限。 */
    FORBIDDEN("FORBIDDEN", "没有操作权限", HttpStatus.FORBIDDEN),

    /** 资源不存在。 */
    NOT_FOUND("NOT_FOUND", "资源不存在", HttpStatus.NOT_FOUND),

    /** 资源状态冲突。 */
    CONFLICT("CONFLICT", "资源状态冲突", HttpStatus.CONFLICT),

    /**
     * 该路径不支持这个 HTTP 方法。
     *
     * <p>⚠️ 语义是 <strong>405</strong>：客户端把方法写错了，服务端没坏。
     * 若不单列，Spring 的 {@code HttpRequestMethodNotSupportedException} 会落进
     * {@code Exception} 兜底变成 <strong>500</strong> —— 5xx 告警被这类请求污染。
     */
    METHOD_NOT_ALLOWED("METHOD_NOT_ALLOWED", "该路径不支持此 HTTP 方法", HttpStatus.METHOD_NOT_ALLOWED),

    /** 不支持的请求体类型（语义 <strong>415</strong>，同上：客户端问题不该是 500）。 */
    UNSUPPORTED_MEDIA_TYPE(
            "UNSUPPORTED_MEDIA_TYPE", "不支持的请求体类型", HttpStatus.UNSUPPORTED_MEDIA_TYPE),

    /** 目标模块已被禁用（实施文档 §4.3 热插拔）。 */
    MODULE_DISABLED("MODULE_DISABLED", "目标模块已被禁用", HttpStatus.SERVICE_UNAVAILABLE),

    /** 目标功能未启用（Feature Flag）。 */
    FEATURE_DISABLED("FEATURE_DISABLED", "目标功能未启用", HttpStatus.FORBIDDEN),

    /** 缺少租户上下文（实施文档 §11、§56）。 */
    TENANT_REQUIRED("TENANT_REQUIRED", "缺少租户上下文", HttpStatus.BAD_REQUEST),

    /** 高危操作需要二次确认（实施文档 §15、§58）。 */
    CONFIRMATION_REQUIRED("CONFIRMATION_REQUIRED", "高危操作需要二次确认", HttpStatus.PRECONDITION_REQUIRED),

    /** 未预期的服务器内部错误。 */
    INTERNAL_ERROR("INTERNAL_ERROR", "服务器内部错误", HttpStatus.INTERNAL_SERVER_ERROR);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    ErrorCode(String code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    /** @return 响应体中的业务码。 */
    public String code() {
        return code;
    }

    /** @return 默认提示文案。 */
    public String message() {
        return message;
    }

    /** @return 对应的 HTTP 状态码。 */
    public HttpStatus httpStatus() {
        return httpStatus;
    }
}
