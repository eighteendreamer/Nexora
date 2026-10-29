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
import com.nexora.requirement.api.RequirementQueryFacade;
import com.nexora.requirement.api.RequirementSnapshot;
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
 * M07 门面调用失败时的错误翻译（用例模块）。
 *
 * <p>守的是「门面<strong>抛异常</strong>」这一分支。此前本适配器只判断 Bean 是否存在，
 * 运行期失败会冒到全局处理器变成 <strong>500</strong>。
 *
 * <p>可达性：M07 的 {@code RequirementQueryFacadeImpl} 只在
 * {@code IllegalArgumentException} 上做翻译，<strong>不捕获数据访问异常</strong>。
 *
 * <p><strong>四条分支必须互不吞并</strong>——这是本类存在的理由：
 *
 * <table border="1">
 *   <caption>四种结果，四种指引</caption>
 *   <tr><th>情况</th><th>HTTP</th><th>用户该做什么</th></tr>
 *   <tr><td>门面抛 {@code DataAccessException}</td><td><strong>503</strong></td><td>等恢复 / 找运维</td></tr>
 *   <tr><td>需求不存在</td><td>404</td><td>检查 {@code requirementId}</td></tr>
 *   <tr><td>跨项目</td><td>409</td><td>换一条本项目里的需求</td></tr>
 *   <tr><td>不可写（终态 / 项目归档）</td><td>409</td><td>换一条需求</td></tr>
 * </table>
 *
 * <p>后三种都是<strong>有效答案</strong>，绝不能因为「依赖可能有问题」就统一报 503。
 */
class RequirementFacadeAdapterErrorTranslationTest {

    private static final long TENANT = 7L;

    private static final long CASE_PROJECT = 55L;

    private static final long REQUIREMENT = 41L;

    private static <T> ObjectProvider<T> provider(T value) {
        @SuppressWarnings("unchecked")
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }

    private static RequirementFacadeAdapter adapter(RequirementQueryFacade facade) {
        return new RequirementFacadeAdapter(provider(facade));
    }

    private static RequirementSnapshot snapshot(Long projectId) {
        return new RequirementSnapshot(
                REQUIREMENT, TENANT, projectId, "REQ-000041", "需求标题", "APPROVED",
                "STORY", null, null, null, "2026-10-01T00:00:00Z", "2026-10-01T00:00:00Z");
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
    @DisplayName("写路径读取需求失败：503 且保留根因")
    void 写路径读取需求失败按503拒绝并保留根因() {
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        DataAccessException failure = new DataAccessResourceFailureException("requirement 库不可用");
        when(facade.findById(anyLong(), anyLong())).thenThrow(failure);

        assertThatThrownBy(() -> adapter(facade).requireLinkable(TENANT, CASE_PROJECT, REQUIREMENT))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode())
                            .isEqualTo(TestCaseApiErrorCode.API_DEPENDENCY_MISSING);
                    assertThat(error.getCause()).isSameAs(failure);
                });
    }

    @Test
    @DisplayName("写路径校验可写性失败：503 而不是 409「目标不可写」")
    void 写路径校验可写性失败按503拒绝而不是409() {
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        when(facade.findById(anyLong(), anyLong())).thenReturn(Optional.of(snapshot(CASE_PROJECT)));
        when(facade.isRequirementWritable(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        assertThatThrownBy(() -> adapter(facade).requireLinkable(TENANT, CASE_PROJECT, REQUIREMENT))
                .as("降级成 false 会报 409「该需求当前不可修改」，用户会去换一条需求，"
                        + "而真相是需求模块挂了")
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TestCaseApiErrorCode.API_DEPENDENCY_MISSING));
    }

    @Test
    @DisplayName("写路径拒绝时不产生降级记录")
    void 写路径拒绝时不产生读降级记录() {
        bindRequest();
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        when(facade.findById(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        assertThatThrownBy(() -> adapter(facade).requireLinkable(TENANT, CASE_PROJECT, REQUIREMENT))
                .isInstanceOf(NexoraException.class);

        assertThat(DegradationCollector.collected()).isEmpty();
    }

    // ── 写路径：三种有效答案（反向断言，不能被 503 吞并）────────────────

    @Test
    @DisplayName("需求不存在：404 而不是 503")
    void 需求不存在时是404() {
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        when(facade.findById(anyLong(), anyLong())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> adapter(facade).requireLinkable(TENANT, CASE_PROJECT, REQUIREMENT))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TestCaseErrorCode.TEST_CASE_LINK_TARGET_NOT_FOUND));
    }

    @Test
    @DisplayName("跨项目：409 CROSS_PROJECT 而不是 503")
    void 跨项目时是409() {
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        when(facade.findById(anyLong(), anyLong())).thenReturn(Optional.of(snapshot(66L)));

        assertThatThrownBy(() -> adapter(facade).requireLinkable(TENANT, CASE_PROJECT, REQUIREMENT))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TestCaseErrorCode.TEST_CASE_LINK_CROSS_PROJECT));
    }

    @Test
    @DisplayName("项目为空的需求（DRAFT）：按跨项目处理，不是 503")
    void 需求项目为空时按跨项目处理() {
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        when(facade.findById(anyLong(), anyLong())).thenReturn(Optional.of(snapshot(null)));

        assertThatThrownBy(() -> adapter(facade).requireLinkable(TENANT, CASE_PROJECT, REQUIREMENT))
                .as("一条还没定项目的需求无法证明它在用例的项目里 —— 但不能说「模块挂了」")
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TestCaseErrorCode.TEST_CASE_LINK_CROSS_PROJECT));
    }

    @Test
    @DisplayName("不可写（返回 false）：409 NOT_WRITABLE 而不是 503")
    void 不可写时是409而不是503() {
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        when(facade.findById(anyLong(), anyLong())).thenReturn(Optional.of(snapshot(CASE_PROJECT)));
        when(facade.isRequirementWritable(anyLong(), anyLong())).thenReturn(false);

        assertThatThrownBy(() -> adapter(facade).requireLinkable(TENANT, CASE_PROJECT, REQUIREMENT))
                .as("false 是**有效答案**（终态 / 项目归档），不是「调用失败」")
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TestCaseErrorCode.TEST_CASE_LINK_TARGET_NOT_WRITABLE));
    }

    // ── 读路径：降级 ───────────────────────────────────────────────────

    @Test
    @DisplayName("读路径查询失败：空 + REQUIREMENT_READ_FAILED")
    void 读路径查询失败降级为空并记录降级() {
        bindRequest();
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        when(facade.findById(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        RequirementFacadeAdapter adapter = adapter(facade);
        assertThat(adapter.findQuietly(TENANT, REQUIREMENT)).isEmpty();

        assertThat(DegradationCollector.collected())
                .extracting(Degradation::impact)
                .containsExactly("REQUIREMENT_READ_FAILED");
        assertThat(adapter.degradations())
                .as("标题显示成「需求 #456」时必须带降级记录")
                .extracting(Degradation::impact)
                .contains("REQUIREMENT_READ_FAILED");
    }

    @Test
    @DisplayName("读路径查不到需求：空且不产生降级记录（反向断言）")
    void 查不到需求时不算降级() {
        bindRequest();
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        when(facade.findById(anyLong(), anyLong())).thenReturn(Optional.empty());

        RequirementFacadeAdapter adapter = adapter(facade);
        assertThat(adapter.findQuietly(TENANT, REQUIREMENT)).isEmpty();
        assertThat(DegradationCollector.collected()).isEmpty();
        assertThat(adapter.degradations()).isEmpty();
    }

    @Test
    @DisplayName("读路径入参为空时短路，不调用门面")
    void 入参为空时短路() {
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        assertThat(adapter(facade).findQuietly(TENANT, null)).isEmpty();
        verifyNoInteractions(facade);
    }

    // ── 装配期与合并 ───────────────────────────────────────────────────

    @Test
    @DisplayName("门面缺席：读降级、写 503")
    void 门面缺席时读降级写拒绝() {
        RequirementFacadeAdapter adapter = new RequirementFacadeAdapter(provider(null));

        assertThat(adapter.findQuietly(TENANT, REQUIREMENT)).isEmpty();
        assertThat(adapter.degradations())
                .extracting(Degradation::impact)
                .containsExactly("DEPENDENCY_UNAVAILABLE");

        assertThatThrownBy(() -> adapter.requireLinkable(TENANT, CASE_PROJECT, REQUIREMENT))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TestCaseApiErrorCode.API_DEPENDENCY_MISSING));
    }

    @Test
    @DisplayName("装配期记录与运行期记录合并后两类都保留")
    void 装配期记录与运行期记录合并后两类都保留() {
        bindRequest();
        RequirementFacadeAdapter adapter = new RequirementFacadeAdapter(provider(null));
        assertThat(adapter.degradations())
                .extracting(Degradation::impact)
                .containsExactly("DEPENDENCY_UNAVAILABLE");

        DegradationCollector.record(Degradation.of(
                "requirement", "REQUIREMENT_READ_FAILED", "运行期注入"));

        assertThat(adapter.degradations())
                .extracting(Degradation::impact)
                .containsExactlyInAnyOrder("DEPENDENCY_UNAVAILABLE", "REQUIREMENT_READ_FAILED");
    }

    @Test
    @DisplayName("只返回 requirement 依赖的记录：别的模块的降级不得被夹带")
    void 不夹带其他依赖的降级记录() {
        bindRequest();
        RequirementFacadeAdapter adapter = new RequirementFacadeAdapter(provider(null));
        DegradationCollector.record(Degradation.of(
                "task", "TASK_READ_FAILED", "任务模块的降级"));

        assertThat(adapter.degradations())
                .extracting(Degradation::dependency)
                .containsOnly("requirement");
    }

    // ── 不翻译编程错误 ─────────────────────────────────────────────────

    @Test
    @DisplayName("编程错误不被伪装成依赖不可用")
    void 编程错误不被伪装成依赖不可用() {
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        NullPointerException programmingError = new NullPointerException("拼写错误");
        when(facade.findById(anyLong(), anyLong())).thenThrow(programmingError);

        assertThatThrownBy(() -> adapter(facade).requireLinkable(TENANT, CASE_PROJECT, REQUIREMENT))
                .as("只捕 DataAccessException：把 NPE 也翻成 503 会让真正的缺陷永远看不见")
                .isSameAs(programmingError);
    }

    @Test
    @DisplayName("正常返回不被包装")
    void 正常返回不被包装() {
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        RequirementSnapshot snapshot = snapshot(CASE_PROJECT);
        when(facade.findById(anyLong(), anyLong())).thenReturn(Optional.of(snapshot));
        when(facade.isRequirementWritable(anyLong(), anyLong())).thenReturn(true);

        RequirementFacadeAdapter adapter = adapter(facade);
        assertThat(adapter.requireLinkable(TENANT, CASE_PROJECT, REQUIREMENT)).isSameAs(snapshot);
        assertThat(adapter.findQuietly(TENANT, REQUIREMENT)).containsSame(snapshot);
        assertThat(adapter.degradations()).isEmpty();
    }
}
