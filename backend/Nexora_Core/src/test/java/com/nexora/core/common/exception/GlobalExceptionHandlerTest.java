package com.nexora.core.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.core.common.response.Result;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.core.MethodParameter;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.json.JsonMapper;

/**
 * 全局异常处理器测试。
 *
 * <p>重点覆盖 O-16 落地后的新行为：<strong>业务异常携带的数据要进失败响应的 {@code data}</strong>，
 * 且<strong>不携带时必须退回两参数重载</strong>（不在报文里制造
 * {@code "data": null} 与字段缺席的假区分）。
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @AfterEach
    void 清理请求上下文() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void 不携带数据的业务异常应返回空data() {
        ResponseEntity<Result<Object>> response =
                handler.handleNexoraException(new NexoraException(ErrorCode.NOT_FOUND, "没找到"));

        assertThat(response.getStatusCode()).isEqualTo(ErrorCode.NOT_FOUND.httpStatus());
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo("NOT_FOUND");
        assertThat(response.getBody().message()).isEqualTo("没找到");
        assertThat(response.getBody().data()).isNull();
    }

    @Test
    void 携带数据的业务异常应把数据写进响应() {
        // O-16 的验收点：乐观锁冲突要把最新版本号交给调用方，
        // 否则前端只能整页重载（原 D46 缺口）
        NexoraException conflict = new NexoraException(
                ErrorCode.CONFLICT, "任务已被他人修改，当前版本为 7", new Snapshot(7L, "IN_PROGRESS"));

        ResponseEntity<Result<Object>> response = handler.handleNexoraException(conflict);

        assertThat(response.getStatusCode()).isEqualTo(ErrorCode.CONFLICT.httpStatus());
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().data()).isEqualTo(new Snapshot(7L, "IN_PROGRESS"));
    }

    @Test
    void 显式传null的业务异常不应在报文里出现data字段() {
        // 这是本测试最关键的一条：区分「后端没给数据」与「后端给了 null」
        // 在前端是不可行的，因此**只能让 null 走不带 data 的那条重载**
        NexoraException noData = new NexoraException(ErrorCode.CONFLICT, "冲突", null);

        ResponseEntity<Result<Object>> response = handler.handleNexoraException(noData);

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().data()).isNull();
        assertThat(json(response.getBody())).doesNotContain("\"data\"");
    }

    @Test
    void 携带数据时序列化应出现data字段() {
        NexoraException conflict = new NexoraException(
                ErrorCode.CONFLICT, "冲突", new Snapshot(7L, "DONE"));

        ResponseEntity<Result<Object>> response = handler.handleNexoraException(conflict);

        assertThat(json(response.getBody()))
                .contains("\"data\":{")
                .contains("\"version\":7")
                .contains("\"status\":\"DONE\"");
    }

    @Test
    void 携带数据的异常仍按错误码的HTTP状态返回() {
        NexoraException conflict = new NexoraException(
                ErrorCode.CONFLICT, "冲突", new Snapshot(1L, "TODO"));

        ResponseEntity<Result<Object>> response = handler.handleNexoraException(conflict);

        assertThat(response.getStatusCode().value()).isEqualTo(409);
    }

    @Test
    void 路径变量类型不匹配应返回400而不是500() throws Exception {
        // ⚠️ M20 的 API 集成测试发现：`GET /notifications/send` 匹配到 `/{id}`，
        //    于是 "send" 解析 long 失败 → MethodArgumentTypeMismatchException
        //    → 落到 `@ExceptionHandler(Exception.class)` 兜底成 **500**。
        //    而「id 写成了非数字」是**客户端错误**，必须是 400 ——
        //    500 会污染 5xx 告警，并把用户引向「联系运维」而不是「改 URL」。
        MethodParameter parameter =
                new MethodParameter(
                        GlobalExceptionHandler.class.getDeclaredMethod(
                                "handleTypeMismatch", MethodArgumentTypeMismatchException.class),
                        0);
        MethodArgumentTypeMismatchException ex =
                new MethodArgumentTypeMismatchException(
                        "send", Long.class, "id", parameter,
                        new NumberFormatException("For input string: \"send\""));

        ResponseEntity<Result<Void>> response = handler.handleTypeMismatch(ex);

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo("BAD_REQUEST");
    }

    // ── 以下三条：**客户端错误不该是 500**（2026-10-21/22 两轮实测各抓到一处）────────

    @Test
    void 方法不支持应返回405而不是500() {
        // 实测现场：GET 一个只有 PATCH 的路径 → 原先落进 Exception 兜底 → 500。
        // 后果：5xx 告警被「客户端方法写错」污染，而调用方会去查服务端（正确动作是改方法）。
        ResponseEntity<Result<Void>> response = handler.handleMethodNotSupported(
                new HttpRequestMethodNotSupportedException("GET"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo("METHOD_NOT_ALLOWED");
    }

    @Test
    void 请求体类型不支持应返回415而不是500() {
        ResponseEntity<Result<Void>> response = handler.handleMediaTypeNotSupported(
                new HttpMediaTypeNotSupportedException("text/plain"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo("UNSUPPORTED_MEDIA_TYPE");
    }

    @Test
    void 唯一约束冲突应返回409且只带约束名不带数据值() {
        // 实测现场：并发「先查后插」撞 uk_* → 500。PG 的消息里带着
        // `Key (tenant_id, code)=(1, SECRET-CODE)` —— 那是真实数据，不能进响应。
        DuplicateKeyException conflict = new DuplicateKeyException(
                "### Error updating database.",
                new RuntimeException("ERROR: duplicate key value violates unique constraint "
                        + "\"uk_sys_dictionary_type\"\n"
                        + "  详细：Key (tenant_id, code)=(1, SECRET-CODE) already exists."));

        ResponseEntity<Result<Void>> response = handler.handleDuplicateKey(conflict);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo("CONFLICT");
        assertThat(response.getBody().message()).contains("uk_sys_dictionary_type");
        assertThat(response.getBody().message())
                .as("约束名之外的值一律不出现 —— 那是真实数据")
                .doesNotContain("SECRET-CODE");
    }

    @Test
    void 请求体缺失应返回400而不是500() {
        // 实测现场（2026-10-23 M08 深链路）：对一个**要求 body** 的 DELETE 不带 body 调用
        // → Spring 抛 HttpMessageNotReadableException → 原先落进 Exception 兜底 → 500。
        // 与 405 / 415 同族：客户端把请求写错了，服务端没坏。
        ResponseEntity<Result<Void>> response = handler.handleMessageNotReadable(
                new HttpMessageNotReadableException(
                        "Required request body is missing", (org.springframework.http.HttpInputMessage) null));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo("BAD_REQUEST");
    }

    /** 用于断言的现状快照（与 M08 的冲突快照同构）。 */
    private record Snapshot(long version, String status) {
    }

    private String json(Result<Object> body) {
        return JsonMapper.builder().build().writeValueAsString(body);
    }

    /** 让需要 traceId 的路径有请求上下文（当前用例不依赖，保留供后续扩展）。 */
    @SuppressWarnings("unused")
    private void 绑定请求上下文() {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest()));
    }
}
