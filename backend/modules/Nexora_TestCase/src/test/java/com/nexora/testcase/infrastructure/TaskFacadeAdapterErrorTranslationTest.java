package com.nexora.testcase.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.task.api.TaskQueryFacade;
import com.nexora.task.api.TaskSnapshot;
import com.nexora.testcase.api.TestCaseApiErrorCode;
import com.nexora.testcase.domain.TestCaseErrorCode;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * M08 门面调用失败时的错误翻译（用例模块）。
 *
 * <p>与 {@link RequirementFacadeAdapterErrorTranslationTest} <strong>逐字同形</strong>，
 * 但两者刻意不合并（错误码文案的名词不同、快照的可空性不同，见
 * {@link TaskFacadeAdapter} 的类注释）。
 *
 * <p>可达性：M08 的 {@code TaskQueryFacadeImpl} 只捕
 * {@code IllegalArgumentException} 与 {@code DateTimeParseException}，
 * <strong>不捕获数据访问异常</strong>——此前会冒到全局处理器变成 500。
 *
 * <p><strong>一个 M09 特有的边界</strong>：{@code TaskSnapshot.projectId} 恒非空
 * （任务必然属于一个项目），所以这里<strong>没有</strong>「需求侧那种
 * {@code projectId == null} 按跨项目处理」的分支。少测这一条是刻意的——
 * 为一条永远不会发生的分支写用例，会让后人以为它真的会发生。
 */
class TaskFacadeAdapterErrorTranslationTest {

    private static final long TENANT = 7L;

    private static final long CASE_PROJECT = 55L;

    private static final long TASK = 300L;

    private static <T> ObjectProvider<T> provider(T value) {
        @SuppressWarnings("unchecked")
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }

    private static TaskFacadeAdapter adapter(TaskQueryFacade facade) {
        return new TaskFacadeAdapter(provider(facade));
    }

    private static TaskSnapshot snapshot(long projectId) {
        return new TaskSnapshot(
                TASK, TENANT, projectId, "TASK000300", "任务标题", "IN_PROGRESS", "TASK",
                null, null, null, null, "2026-10-01T00:00:00Z", "2026-10-01T00:00:00Z");
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static void bindRequest() {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest()));
    }

    // ── 写路径：503 ────────────────────────────────────────────────────

    @Test
    @DisplayName("写路径读取任务失败：503 且保留根因")
    void 写路径读取任务失败按503拒绝并保留根因() {
        TaskQueryFacade facade = mock(TaskQueryFacade.class);
        DataAccessException failure = new DataAccessResourceFailureException("task 库不可用");
        when(facade.findById(anyLong(), anyLong())).thenThrow(failure);

        assertThatThrownBy(() -> adapter(facade).requireLinkable(TENANT, CASE_PROJECT, TASK))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode())
                            .isEqualTo(TestCaseApiErrorCode.API_DEPENDENCY_MISSING);
                    assertThat(error.getCause()).isSameAs(failure);
                });
    }

    @Test
    @DisplayName("写路径校验可写性失败：503 而不是 409「目标不可写」")
    void 写路径校验可写性失败按503拒绝而不是409() {
        TaskQueryFacade facade = mock(TaskQueryFacade.class);
        when(facade.findById(anyLong(), anyLong())).thenReturn(Optional.of(snapshot(CASE_PROJECT)));
        when(facade.isTaskWritable(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        assertThatThrownBy(() -> adapter(facade).requireLinkable(TENANT, CASE_PROJECT, TASK))
                .as("降级成 false 会报 409「该任务当前不可修改」——用户会去换一条任务，"
                        + "而真相是任务模块挂了")
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TestCaseApiErrorCode.API_DEPENDENCY_MISSING));
    }

    @Test
    @DisplayName("写路径拒绝时不产生降级记录")
    void 写路径拒绝时不产生读降级记录() {
        bindRequest();
        TaskQueryFacade facade = mock(TaskQueryFacade.class);
        when(facade.findById(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        assertThatThrownBy(() -> adapter(facade).requireLinkable(TENANT, CASE_PROJECT, TASK))
                .isInstanceOf(NexoraException.class);

        assertThat(DegradationCollector.collected()).isEmpty();
    }

    // ── 写路径：三种有效答案（反向断言，不能被 503 吞并）────────────────

    @Test
    @DisplayName("任务不存在：404 而不是 503")
    void 任务不存在时是404() {
        TaskQueryFacade facade = mock(TaskQueryFacade.class);
        when(facade.findById(anyLong(), anyLong())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> adapter(facade).requireLinkable(TENANT, CASE_PROJECT, TASK))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TestCaseErrorCode.TEST_CASE_LINK_TARGET_NOT_FOUND));
    }

    @Test
    @DisplayName("跨项目：409 CROSS_PROJECT 而不是 503")
    void 跨项目时是409() {
        TaskQueryFacade facade = mock(TaskQueryFacade.class);
        when(facade.findById(anyLong(), anyLong())).thenReturn(Optional.of(snapshot(66L)));

        assertThatThrownBy(() -> adapter(facade).requireLinkable(TENANT, CASE_PROJECT, TASK))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TestCaseErrorCode.TEST_CASE_LINK_CROSS_PROJECT));
    }

    @Test
    @DisplayName("不可写（返回 false）：409 NOT_WRITABLE 而不是 503")
    void 不可写时是409而不是503() {
        TaskQueryFacade facade = mock(TaskQueryFacade.class);
        when(facade.findById(anyLong(), anyLong())).thenReturn(Optional.of(snapshot(CASE_PROJECT)));
        when(facade.isTaskWritable(anyLong(), anyLong())).thenReturn(false);

        assertThatThrownBy(() -> adapter(facade).requireLinkable(TENANT, CASE_PROJECT, TASK))
                .as("false 是**有效答案**（终态 / 项目归档 / M06 不可用的 fail-closed），"
                        + "不是「调用失败」")
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TestCaseErrorCode.TEST_CASE_LINK_TARGET_NOT_WRITABLE));
    }

    // ── 读路径：降级 ───────────────────────────────────────────────────

    @Test
    @DisplayName("读路径查询失败：空 + TASK_READ_FAILED")
    void 读路径查询失败降级为空并记录降级() {
        bindRequest();
        TaskQueryFacade facade = mock(TaskQueryFacade.class);
        when(facade.findById(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        TaskFacadeAdapter adapter = adapter(facade);
        assertThat(adapter.findQuietly(TENANT, TASK)).isEmpty();

        assertThat(DegradationCollector.collected())
                .extracting(Degradation::impact)
                .containsExactly("TASK_READ_FAILED");
        assertThat(adapter.degradations())
                .as("标题显示成「任务 #300」时必须带降级记录")
                .extracting(Degradation::impact)
                .contains("TASK_READ_FAILED");
    }

    @Test
    @DisplayName("读路径查不到任务：空且不产生降级记录（反向断言）")
    void 查不到任务时不算降级() {
        bindRequest();
        TaskQueryFacade facade = mock(TaskQueryFacade.class);
        when(facade.findById(anyLong(), anyLong())).thenReturn(Optional.empty());

        TaskFacadeAdapter adapter = adapter(facade);
        assertThat(adapter.findQuietly(TENANT, TASK)).isEmpty();
        assertThat(DegradationCollector.collected()).isEmpty();
        assertThat(adapter.degradations()).isEmpty();
    }

    @Test
    @DisplayName("读路径入参为空时短路，不调用门面")
    void 入参为空时短路() {
        TaskQueryFacade facade = mock(TaskQueryFacade.class);
        assertThat(adapter(facade).findQuietly(TENANT, null)).isEmpty();
        verifyNoInteractions(facade);
    }

    // ── 装配期与合并 ───────────────────────────────────────────────────

    @Test
    @DisplayName("门面缺席：读降级、写 503")
    void 门面缺席时读降级写拒绝() {
        TaskFacadeAdapter adapter = new TaskFacadeAdapter(provider(null));

        assertThat(adapter.findQuietly(TENANT, TASK)).isEmpty();
        assertThat(adapter.degradations())
                .extracting(Degradation::impact)
                .containsExactly("DEPENDENCY_UNAVAILABLE");

        assertThatThrownBy(() -> adapter.requireLinkable(TENANT, CASE_PROJECT, TASK))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TestCaseApiErrorCode.API_DEPENDENCY_MISSING));
    }

    @Test
    @DisplayName("装配期记录与运行期记录合并后两类都保留")
    void 装配期记录与运行期记录合并后两类都保留() {
        bindRequest();
        TaskFacadeAdapter adapter = new TaskFacadeAdapter(provider(null));
        assertThat(adapter.degradations())
                .extracting(Degradation::impact)
                .containsExactly("DEPENDENCY_UNAVAILABLE");

        DegradationCollector.record(Degradation.of(
                "task", "TASK_READ_FAILED", "运行期注入"));

        assertThat(adapter.degradations())
                .extracting(Degradation::impact)
                .containsExactlyInAnyOrder("DEPENDENCY_UNAVAILABLE", "TASK_READ_FAILED");
    }

    @Test
    @DisplayName("只返回 task 依赖的记录：别的模块的降级不得被夹带")
    void 不夹带其他依赖的降级记录() {
        bindRequest();
        TaskFacadeAdapter adapter = new TaskFacadeAdapter(provider(null));
        DegradationCollector.record(Degradation.of(
                "requirement", "REQUIREMENT_READ_FAILED", "需求模块的降级"));

        assertThat(adapter.degradations())
                .extracting(Degradation::dependency)
                .containsOnly("task");
    }

    // ── 不翻译编程错误 ─────────────────────────────────────────────────

    @Test
    @DisplayName("编程错误不被伪装成依赖不可用")
    void 编程错误不被伪装成依赖不可用() {
        TaskQueryFacade facade = mock(TaskQueryFacade.class);
        NullPointerException programmingError = new NullPointerException("拼写错误");
        when(facade.findById(anyLong(), anyLong())).thenThrow(programmingError);

        assertThatThrownBy(() -> adapter(facade).requireLinkable(TENANT, CASE_PROJECT, TASK))
                .as("只捕 DataAccessException：把 NPE 也翻成 503 会让真正的缺陷永远看不见")
                .isSameAs(programmingError);
    }

    @Test
    @DisplayName("正常返回不被包装")
    void 正常返回不被包装() {
        TaskQueryFacade facade = mock(TaskQueryFacade.class);
        TaskSnapshot snapshot = snapshot(CASE_PROJECT);
        when(facade.findById(anyLong(), anyLong())).thenReturn(Optional.of(snapshot));
        when(facade.isTaskWritable(anyLong(), anyLong())).thenReturn(true);

        TaskFacadeAdapter adapter = adapter(facade);
        assertThat(adapter.requireLinkable(TENANT, CASE_PROJECT, TASK)).isSameAs(snapshot);
        assertThat(adapter.findQuietly(TENANT, TASK)).containsSame(snapshot);
        assertThat(adapter.degradations()).isEmpty();
    }
}
