package com.nexora.audit.api;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * 对外 Facade 的入参校验错误码。
 *
 * <p>与 {@code domain.AuditErrorCode} 分开：那个是模块内部（HTTP 层也用）的错误码，
 * 这个是**给其它模块调用时**用的。分开的理由是二者的使用者不同——
 * 内部错误码可以随实现调整，而跨模块契约上的错误码一旦发布就要保持稳定。
 */
public enum AuditApiErrorCode implements NexoraError {

    /** 查询窗口非法（时间为空、起止颠倒、跨度上限非正数）。 */
    WINDOW_INVALID("AUDIT_WINDOW_INVALID", "审计查询窗口非法", HttpStatus.BAD_REQUEST),

    /** 查询跨度过大。 */
    WINDOW_TOO_WIDE("AUDIT_WINDOW_TOO_WIDE", "审计查询跨度过大", HttpStatus.BAD_REQUEST);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    AuditApiErrorCode(String code, String message, HttpStatus httpStatus) {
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
