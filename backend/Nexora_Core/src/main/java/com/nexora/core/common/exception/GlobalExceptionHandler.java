package com.nexora.core.common.exception;

import com.nexora.core.common.response.Result;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

/**
 * 全局异常处理器。
 *
 * <p>保证任何异常都以实施文档 §45 的统一响应体返回，并携带 traceId；
 * 同时避免 AGENTS.md 禁止的「无上下文报错」。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 业务异常：可预期，按 WARN 记录，不打印堆栈。 */
    @ExceptionHandler(NexoraException.class)
    public ResponseEntity<Result<Object>> handleNexoraException(NexoraException ex) {
        NexoraError errorCode = ex.getErrorCode();
        log.warn("业务异常 code={} message={}", errorCode.code(), ex.getMessage());
        return ResponseEntity.status(errorCode.httpStatus()).body(failureBody(ex, errorCode));
    }

    /**
     * 构造业务异常的失败响应体。
     *
     * <p><strong>为 {@code null} 时必须退回不带 data 的重载</strong>：三参数版会让报文里出现
     * {@code "data": null}，而它与「字段缺席」在多数前端写法下都是 {@code undefined}
     * ——调用方区分不出来，就不该制造这种区分（见 {@code Result#failure(NexoraError, String, Object)}）。
     *
     * @param ex        业务异常（可能携带数据）
     * @param errorCode 异常对应的错误码
     * @return 失败响应体
     */
    private Result<Object> failureBody(NexoraException ex, NexoraError errorCode) {
        Object data = ex.getData();
        return data == null
                ? Result.failure(errorCode, ex.getMessage())
                : Result.failure(errorCode, ex.getMessage(), data);
    }

    /** {@code @RequestBody} 上的 Jakarta Validation 校验失败。 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        String detail = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .collect(Collectors.joining("; "));
        log.warn("请求体校验失败 {}", detail);
        return ResponseEntity.status(ErrorCode.VALIDATION_ERROR.httpStatus())
                .body(Result.failure(ErrorCode.VALIDATION_ERROR, detail));
    }

    /** 方法级（如 {@code @RequestParam}、{@code @PathVariable}）校验失败。 */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<Result<Void>> handleHandlerMethodValidation(HandlerMethodValidationException ex) {
        String detail = ex.getAllErrors().stream()
                .map(error -> String.valueOf(error.getDefaultMessage()))
                .collect(Collectors.joining("; "));
        log.warn("方法参数校验失败 {}", detail);
        return ResponseEntity.status(ErrorCode.VALIDATION_ERROR.httpStatus())
                .body(Result.failure(ErrorCode.VALIDATION_ERROR, detail));
    }

    /** 直接调用校验器产生的约束冲突。 */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Result<Void>> handleConstraintViolation(ConstraintViolationException ex) {
        String detail = ex.getConstraintViolations().stream()
                .map(ConstraintViolation::getMessage)
                .collect(Collectors.joining("; "));
        log.warn("约束校验失败 {}", detail);
        return ResponseEntity.status(ErrorCode.VALIDATION_ERROR.httpStatus())
                .body(Result.failure(ErrorCode.VALIDATION_ERROR, detail));
    }

    /** 缺少必填请求参数。 */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Result<Void>> handleMissingParameter(MissingServletRequestParameterException ex) {
        String detail = "缺少必填参数 " + ex.getParameterName();
        log.warn(detail);
        return ResponseEntity.status(ErrorCode.BAD_REQUEST.httpStatus())
                .body(Result.failure(ErrorCode.BAD_REQUEST, detail));
    }

    /** 兜底：未预期异常，必须打印完整堆栈，禁止静默吞掉。 */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleUnexpected(Exception ex) {
        log.error("未预期异常", ex);
        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.httpStatus())
                .body(Result.failure(ErrorCode.INTERNAL_ERROR));
    }
}
