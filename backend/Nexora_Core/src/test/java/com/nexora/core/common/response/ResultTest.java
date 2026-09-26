package com.nexora.core.common.response;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.trace.TraceContext;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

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

    @Test
    void 成功响应默认不带降级记录() {
        // 「没有降级」是绝大多数响应的常态，默认值必须为空列表而不是 null：
        // null 会让每个消费方都要先判空，漏判就是一次 NPE
        Result<String> result = Result.success("ok");

        assertThat(result.degradations()).isEmpty();
    }

    @Test
    void 成功响应可携带降级记录且仍为成功() {
        // 降级不是失败：请求确实完成了，只是部分依赖数据缺失。
        // 若把它做成错误，一次组织模块抖动就会升级为「项目列表打不开」
        Degradation degradation = Degradation.of(
                "organization", "ORGANIZATION_NAME_UNAVAILABLE", "组织模块当前不可用");

        Result<String> result = Result.success("ok", List.of(degradation));

        assertThat(result.isSuccess()).isTrue();
        assertThat(result.code()).isEqualTo(ErrorCode.SUCCESS.code());
        assertThat(result.degradations()).containsExactly(degradation);
    }

    @Test
    void 降级记录传null时归一化为空列表() {
        // 传 null 与传空列表都表示「没有降级」，不该产生两种不同报文
        Result<String> result = new Result<>("SUCCESS", "success", "ok", "", null);

        assertThat(result.degradations()).isEmpty();
    }

    @Test
    void 失败响应不携带降级记录() {
        // 降级是「成功但缺一部分数据」，失败已由错误码表达「这次没做成」。
        // 两者同时出现会让调用方无法判断到底是哪种情况
        assertThat(Result.failure(ErrorCode.NOT_FOUND).degradations()).isEmpty();
    }

    @Test
    void 无降级时序列化不出现降级字段() {
        // 字段恒为空数组会让前端不得不区分 [] 与 undefined 两种「没有降级」，
        // 那是没有意义的复杂度；NON_EMPTY 让「没有降级」只有一种形状：字段缺席
        JsonMapper jsonMapper = JsonMapper.builder().build();

        String json = jsonMapper.writeValueAsString(Result.success("ok"));

        assertThat(json).doesNotContain("degradations");
    }

    @Test
    void 有降级时序列化出现降级字段且含机器可读标识() {
        JsonMapper jsonMapper = JsonMapper.builder().build();

        String json = jsonMapper.writeValueAsString(Result.success(
                "ok",
                List.of(Degradation.of(
                        "organization", "ORGANIZATION_NAME_UNAVAILABLE", "组织模块当前不可用"))));

        assertThat(json).contains("degradations");
        assertThat(json).contains("\"dependency\":\"organization\"");
        assertThat(json).contains("\"impact\":\"ORGANIZATION_NAME_UNAVAILABLE\"");
        assertThat(json).contains("\"hint\":\"组织模块当前不可用\"");
    }

    // ==================== O-16：失败响应携带 data ====================

    @Test
    void 失败响应可携带业务数据且仍为失败() {
        // O-16 的核心诉求：拒绝操作但告知现状。
        // 判成功必须只看 code/isSuccess——data 非空**不**代表成功
        Result<VersionSnapshot> result = Result.failure(
                ErrorCode.CONFLICT, "任务已被他人修改", new VersionSnapshot(7L, "IN_PROGRESS"));

        assertThat(result.isSuccess()).isFalse();
        assertThat(result.code()).isEqualTo("CONFLICT");
        assertThat(result.data()).isEqualTo(new VersionSnapshot(7L, "IN_PROGRESS"));
    }

    @Test
    void 两参数失败重载不携带数据() {
        // 必须与三参数版有区别：三参数版会把 "data": null 写进报文，
        // 而它与字段缺席在前端都是 undefined。既然区分不出来，就不制造这种区分
        Result<Void> result = Result.failure(ErrorCode.NOT_FOUND, "没找到");

        assertThat(result.data()).isNull();
    }

    @Test
    void 三参数失败重载在数据为null时等同两参数版() {
        // 显式传 null 与不传，在 Result 这一层形状相同；
        // 区分发生在 GlobalExceptionHandler（为 null 时退回两参数重载）
        Result<Void> explicitNull = Result.failure(ErrorCode.NOT_FOUND, "没找到", null);

        assertThat(explicitNull.data()).isNull();
        assertThat(explicitNull.code()).isEqualTo(ErrorCode.NOT_FOUND.code());
    }

    @Test
    void 三参数失败重载仍回退到错误码默认文案() {
        Result<Void> result = Result.failure(ErrorCode.CONFLICT, "  ", null);

        assertThat(result.message()).isEqualTo(ErrorCode.CONFLICT.message());
    }

    @Test
    void 失败响应携带数据时序列化出现data字段() {
        JsonMapper jsonMapper = JsonMapper.builder().build();

        String json = jsonMapper.writeValueAsString(
                Result.failure(ErrorCode.CONFLICT, "冲突", new VersionSnapshot(7L, "DONE")));

        assertThat(json).contains("\"data\":{");
        assertThat(json).contains("\"version\":7");
        assertThat(json).contains("\"status\":\"DONE\"");
    }

    /** 用于断言的现状快照（与 M08 的冲突快照同构）。 */
    private record VersionSnapshot(long version, String status) {
    }
}
