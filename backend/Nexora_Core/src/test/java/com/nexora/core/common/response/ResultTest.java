package com.nexora.core.common.response;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.trace.TraceContext;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * 统一响应体测试，对应实施文档 §45。
 */
class ResultTest {

    @AfterEach
    void 清理上下文() {
        TraceContext.clear();
    }

    @Test
    void 成功响应应携带业务码与链路标识() {
        TraceContext.set("trace-001");

        Result<String> result = Result.success("ok");

        assertThat(result.code()).isEqualTo(ErrorCode.SUCCESS.code());
        assertThat(result.message()).isEqualTo("success");
        assertThat(result.data()).isEqualTo("ok");
        assertThat(result.traceId()).isEqualTo("trace-001");
        assertThat(result.isSuccess()).isTrue();
    }

    @Test
    void 无数据成功响应应返回空数据() {
        Result<Void> result = Result.success();

        assertThat(result.isSuccess()).isTrue();
        assertThat(result.data()).isNull();
    }

    @Test
    void 失败响应应回退到错误码默认文案() {
        Result<Void> result = Result.failure(ErrorCode.NOT_FOUND);

        assertThat(result.code()).isEqualTo("NOT_FOUND");
        assertThat(result.message()).isEqualTo(ErrorCode.NOT_FOUND.message());
        assertThat(result.isSuccess()).isFalse();
    }

    @Test
    void 失败响应应支持覆盖文案() {
        Result<Void> result = Result.failure(ErrorCode.FORBIDDEN, "缺少权限 project:create");

        assertThat(result.code()).isEqualTo("FORBIDDEN");
        assertThat(result.message()).isEqualTo("缺少权限 project:create");
    }

    @Test
    void 未绑定链路上下文时不应抛出异常() {
        Result<String> result = Result.success("ok");

        assertThat(result.traceId()).isEmpty();
    }

    @Test
    void 分页响应应归一化空集合并计算总页数() {
        PageResult<String> page = PageResult.of(null, 1, 20, 100);

        assertThat(page.records()).isEmpty();
        assertThat(page.totalPages()).isEqualTo(5);
    }

    @Test
    void 分页响应在页大小非法时总页数应为零() {
        PageResult<String> page = PageResult.of(List.of("a"), 1, 0, 10);

        assertThat(page.totalPages()).isZero();
    }
}
