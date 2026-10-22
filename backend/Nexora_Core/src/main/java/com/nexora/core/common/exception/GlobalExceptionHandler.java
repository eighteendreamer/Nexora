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
import org.springframework.dao.DuplicateKeyException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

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

    /**
     * 访问了<strong>不存在的端点</strong>：这是客户端错误（<strong>404</strong>），不是 500。
     *
     * <h2>⚠️ 为什么必须单独处理它</h2>
     * <p>未匹配到任何控制器的请求会落到静态资源处理器并抛
     * {@link NoResourceFoundException}，而它会被下面的
     * {@code @ExceptionHandler(Exception.class)} 兜底成 <strong>500</strong> ——
     * 于是「URL 拼错了」被报成「服务器内部错误」。
     *
     * <p>后果有三，都是静默的：
     * <ol>
     *   <li><strong>前端提示错方向</strong>：用户改 URL 就能解决，却被引导去联系运维；</li>
     *   <li><strong>污染 5xx 告警</strong>：爬虫与扫描器每天都在打不存在的路径，
     *       它们会持续制造假的「服务器错误」；</li>
     *   <li><strong>掩盖真的 404</strong>：业务代码返回的 404 与「端点不存在」混在一起。</li>
     * </ol>
     *
     * <p>⚠️ 本方法是 M10 的集成测试发现的（断言「没有读凭据内容的端点」时
     * 期望 404、实际得到 500）。<strong>「路由不存在」本来就该是 404。</strong>
     *
     * @param ex 异常
     * @return 404 统一响应
     */
    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<Result<Void>> handleEndpointNotFound(Exception ex) {
        log.warn("访问了不存在的端点：{}", ex.getMessage());
        return ResponseEntity.status(ErrorCode.NOT_FOUND.httpStatus())
                .body(Result.failure(ErrorCode.NOT_FOUND));
    }

    /**
     * 路径变量 / 查询参数<strong>类型不匹配</strong>：这是客户端错误（<strong>400</strong>），不是 500。
     *
     * <h2>⚠️ 为什么必须单独处理它</h2>
     * <p>把 {@code /api/v1/notifications/abc} 这样的请求交给 {@code @PathVariable long id}
     * 会抛 {@link MethodArgumentTypeMismatchException}，而它会被下面的
     * {@code @ExceptionHandler(Exception.class)} 兜底成 <strong>500</strong> ——
     * 于是「id 写成了非数字」被报成「服务器内部错误」。
     *
     * <p>⚠️ 本方法是 M20 的 API 集成测试发现的：{@code GET /notifications/send}
     * 恰好匹配到 {@code GET /notifications/{id}}（端点 3 是 POST），
     * 于是 {@code "send"} 解析 {@code long} 失败。与 {@link #handleEndpointNotFound}
     * 同一类问题：<strong>客户端错误不该是 5xx</strong> —— 它会污染 5xx 告警，
     * 并把用户引向「联系运维」而不是「改 URL」。
     *
     * @param ex 异常
     * @return 400 统一响应
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Result<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        String detail = "参数 " + ex.getName() + " 的取值不合法：" + ex.getValue();
        log.warn("参数类型不匹配 {}", detail);
        return ResponseEntity.status(ErrorCode.BAD_REQUEST.httpStatus())
                .body(Result.failure(ErrorCode.BAD_REQUEST, detail));
    }

    /**
     * 唯一约束冲突（并发下「先查后插」必然漏掉的那一半）。
     *
     * <h2>⚠️⚠️ 为什么必须有这一条（2026-10-21 并发冒烟实测）</h2>
     * <p>各模块的「查重 + 插入」都是**先查后插**：两个并发请求都能查到「不存在」，
     * 然后第二个 INSERT 撞上库层唯一约束。库层防线本身是对的，
     * 但 Spring 把它抛成 {@code DuplicateKeyException}，而它不属于
     * {@link NexoraException}，于是落进 {@code Exception} 兜底 → <strong>500</strong>。
     *
     * <p>实测两处：{@code uk_discovery_run_running}（M11 并发触发发现）、
     * {@code uk_sys_dictionary_type}（M04 同 code 并发建字典）。
     * 用户看到「服务器内部错误」，而真实原因是「别人先建了」—— 这是一句**能按它去行动**的话。
     *
     * <p>⚠️ 这一条是**兜底**：有具体错误码的模块应当自己捕获并翻译
     * （M11 → {@code RESOURCE_DISCOVERY_IN_PROGRESS}、M04 → {@code DICTIONARY_CODE_DUPLICATED}），
     * 这里只保证「没有模块翻译时也不会是 500」。
     * <p>⚠️ 只回**约束名**，不回 `Key (tenant_id, code)=(1, RACE...)` 那一段 —— 那里是真实数据。
     *
     * @param ex 唯一约束冲突
     * @return 409 统一响应
     */
    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<Result<Void>> handleDuplicateKey(DuplicateKeyException ex) {
        String constraint = constraintName(ex);
        String detail = constraint == null
                ? "唯一约束冲突：目标记录已存在"
                : "唯一约束冲突：" + constraint + " 上已存在相同记录";
        log.warn("唯一约束冲突 {}", detail);
        return ResponseEntity.status(ErrorCode.CONFLICT.httpStatus())
                .body(Result.failure(ErrorCode.CONFLICT, detail));
    }

    /**
     * 从唯一约束异常里取出**约束名**（取不到就返回 {@code null}）。
     *
     * <p>⚠️ 只匹配双引号里的标识符，**不碰**后面的 `=(...)`：那是真实数据。
     *
     * @param ex 异常
     * @return 约束名或 {@code null}
     */
    private static String constraintName(DuplicateKeyException ex) {
        String message = ex.getMostSpecificCause() == null
                ? ex.getMessage()
                : ex.getMostSpecificCause().getMessage();
        if (message == null) {
            return null;
        }
        java.util.regex.Matcher matcher =
                java.util.regex.Pattern.compile("violates unique constraint \"([A-Za-z0-9_]+)\"")
                        .matcher(message);
        return matcher.find() ? matcher.group(1) : null;
    }

    /**
     * 请求方法不被该路径支持（例如对只接受 {@code PATCH} 的端点发 {@code GET}）。
     *
     * <h2>⚠️ 为什么必须单列（2026-10-22 跨租户矩阵实测）</h2>
     * <p>Spring 抛的是 {@code HttpRequestMethodNotSupportedException}，它**不是**
     * {@link NexoraException}，原先落进 {@code Exception} 兜底 → <strong>500</strong>。
     * 于是「客户端方法写错」被记成了「服务端炸了」：
     * <ul>
     *   <li>5xx 告警被这种请求污染，真正的事故淹没在噪声里；</li>
     *   <li>调用方看到「服务器内部错误」，会去查服务端，而正确动作是<strong>改方法</strong>。</li>
     * </ul>
     * <p>语义上这就是 <strong>405</strong>（`Allow` 头由 Spring 自己写）。
     *
     * @param ex 异常
     * @return 405 统一响应
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Result<Void>> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException ex) {
        String detail = "该路径不支持 " + ex.getMethod() + " 方法"
                + (ex.getSupportedHttpMethods() == null
                        ? ""
                        : "，支持：" + ex.getSupportedHttpMethods());
        log.warn("方法不被支持 {}", detail);
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(Result.failure(ErrorCode.METHOD_NOT_ALLOWED, detail));
    }

    /**
     * 请求体类型不支持（例如把表单发给只接受 JSON 的端点）。
     *
     * <p>同上一类：客户端问题不该是 500，语义是 <strong>415</strong>。
     *
     * @param ex 异常
     * @return 415 统一响应
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Result<Void>> handleMediaTypeNotSupported(
            HttpMediaTypeNotSupportedException ex) {
        String detail = "不支持的请求体类型：" + ex.getContentType();
        log.warn("请求体类型不支持 {}", detail);
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .body(Result.failure(ErrorCode.UNSUPPORTED_MEDIA_TYPE, detail));
    }

    /**
     * 请求体缺失或无法解析（例如对一个**要求 body** 的 {@code DELETE} 没传 body）。
     *
     * <h2>⚠️ 为什么必须单列（2026-10-23 M08 深链路实测）</h2>
     * <p>{@code TaskAttachmentController.delete} 的签名是
     * {@code (long, long, @RequestBody DeleteTaskAttachmentRequest)} ——
     * 不带 body 调用时 Spring 抛 {@code HttpMessageNotReadableException}，
     * 它**不是** {@link NexoraException} → 原先落进 {@code Exception} 兜底 → <strong>500</strong>。
     *
     * <p>与 {@code HttpRequestMethodNotSupportedException}（405）、
     * {@code HttpMediaTypeNotSupportedException}（415）是<strong>同一族</strong>：
     * 「客户端把请求写错了，服务端没坏」。语义是 <strong>400</strong>。
     *
     * <p>⚠️ 消息里只给「哪个参数缺了」的<b>简短</b>提示，不回传 Spring 的完整解析异常文本 ——
     * 那里面有请求体片段（可能是 PII）。
     *
     * @param ex 异常
     * @return 400 统一响应
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<Void>> handleMessageNotReadable(
            HttpMessageNotReadableException ex) {
        log.warn("请求体缺失或无法解析：{}", ex.getMessage());
        return ResponseEntity.status(ErrorCode.BAD_REQUEST.httpStatus())
                .body(Result.failure(ErrorCode.BAD_REQUEST, "请求体缺失或格式无法解析"));
    }

    /** 兜底：未预期异常，必须打印完整堆栈，禁止静默吞掉。 */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleUnexpected(Exception ex) {
        log.error("未预期异常", ex);
        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.httpStatus())
                .body(Result.failure(ErrorCode.INTERNAL_ERROR));
    }
}
