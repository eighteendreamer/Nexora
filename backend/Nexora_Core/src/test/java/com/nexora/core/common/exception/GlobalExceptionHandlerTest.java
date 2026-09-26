package com.nexora.core.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.core.common.response.Result;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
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
