package com.nexora.core.common.response;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraError;
import com.nexora.core.trace.TraceContext;

/**
 * 统一响应体，对应实施文档 §45。
 *
 * <pre>
 * {
 *   "code": "SUCCESS",
 *   "message": "success",
 *   "data": {},
 *   "traceId": "..."
 * }
 * </pre>
 *
 * @param <T> 业务数据类型
 */
public record Result<T>(String code, String message, T data, String traceId) {

    /**
     * 构造成功响应。
     *
     * @param data 业务数据，可为 {@code null}
     * @param <T>  业务数据类型
     * @return 成功响应
     */
    public static <T> Result<T> success(T data) {
        return new Result<>(
                ErrorCode.SUCCESS.code(),
                ErrorCode.SUCCESS.message(),
                data,
                TraceContext.currentTraceId());
    }

    /**
     * 构造无数据的成功响应。
     *
     * @return 成功响应，{@code data} 为 {@code null}
     */
    public static Result<Void> success() {
        return Result.<Void>success(null);
    }

    /**
     * 构造失败响应。
     *
     * @param errorCode 错误码，平台级或模块级均可
     * @param message   覆盖默认文案，为空白时回退到错误码默认文案
     * @param <T>       业务数据类型
     * @return 失败响应
     */
    public static <T> Result<T> failure(NexoraError errorCode, String message) {
        String resolved = (message == null || message.isBlank()) ? errorCode.message() : message;
        return new Result<>(errorCode.code(), resolved, null, TraceContext.currentTraceId());
    }

    /**
     * 构造失败响应，使用错误码默认文案。
     *
     * @param errorCode 错误码，平台级或模块级均可
     * @param <T>       业务数据类型
     * @return 失败响应
     */
    public static <T> Result<T> failure(NexoraError errorCode) {
        return failure(errorCode, null);
    }

    /**
     * 是否为成功响应。
     *
     * <p>这是由 {@link #code()} 推导出的便捷判断，<strong>不属于</strong>对外响应契约。
     * 实施文档 §45 定义的响应体只有 code / message / data / traceId 四个字段，
     * 因此这里显式排除序列化，避免响应体多出冗余字段。
     *
     * <p>注：Boot 4 使用 Jackson 3，但其仍依赖 jackson-annotations 2.x，
     * 注解包名为 {@code com.fasterxml.jackson.annotation}。
     *
     * @return 是否为成功响应
     */
    @JsonIgnore
    public boolean isSuccess() {
        return ErrorCode.SUCCESS.code().equals(code);
    }
}
