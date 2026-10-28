package com.nexora.task.infrastructure;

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
import com.nexora.task.api.TaskApiErrorCode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
 * M07 门面调用失败时的错误翻译（任务模块）。
 *
 * <p>守的是「门面<strong>抛异常</strong>」这一分支。此前本适配器只判断 Bean 是否存在，
 * 运行期失败会冒到全局处理器变成 <strong>500</strong>，而契约 §1.7 第 5 条要求
 * <strong>读降级 / 写拒绝</strong>。
 *
 * <p>可达性：M07 的 {@code RequirementQueryFacadeImpl} 只在
 * {@code IllegalArgumentException} 上做翻译，<strong>不捕获数据访问异常</strong>，
 * 读库失败时把它原样抛给调用方。
 *
 * <p><strong>{@code isRequirementWritable} 的失败方向最容易写错</strong>：
 * 它的返回值被塞进 {@code TaskLinkPolicy.RequirementRef} 的「只读」标志位。
 * 失败时返回 {@code false} 会让 {@code requireLinkable} 报
 * <strong>409「需求只读」</strong>——用户会去找需求负责人解锁，而真相是模块挂了。
 * 这与「M06 的 {@code isProjectVisible} 失败必须抛 503」是同一条判据。
 */
class RequirementFacadeAdapterErrorTranslationTest {

    private static final long TENANT = 7L;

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

    private static RequirementSnapshot snapshot(long id) {
        return new RequirementSnapshot(
                id, TENANT, 55L, "REQ-00000" + id, "需求标题", "APPROVED",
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

    // ── 写路径：拒绝 ───────────────────────────────────────────────────

    @Test
    @DisplayName("写路径批量读取需求失败：503 且保留根因")
    void 写路径批量读取失败按503拒绝并保留根因() {
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        DataAccessException failure = new DataAccessResourceFailureException("requirement 库不可用");
        when(facade.findAllByIds(anyLong(), org.mockito.ArgumentMatchers.anyCollection()))
                .thenThrow(failure);

        assertThatThrownBy(() -> adapter(facade).requireByIds(TENANT, List.of(REQUIREMENT)))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode())
                            .isEqualTo(TaskApiErrorCode.API_DEPENDENCY_MISSING);
                    assertThat(error.getCause()).isSameAs(failure);
                });
    }

    @Test
    @DisplayName("写路径校验需求可写性失败：503 而不是 false")
    void 写路径校验可写性失败按503拒绝而不是返回false() {
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        when(facade.isRequirementWritable(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        assertThatThrownBy(() -> adapter(facade).isRequirementWritable(TENANT, REQUIREMENT))
                .as("返回 false 会被 TaskLinkPolicy 读成「需求只读」→ 409，"
                        + "用户会去找需求负责人解锁，而真相是需求模块挂了")
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TaskApiErrorCode.API_DEPENDENCY_MISSING));
    }

    @Test
    @DisplayName("写路径拒绝时不产生降级记录")
    void 写路径拒绝时不产生读降级记录() {
        bindRequest();
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        when(facade.isRequirementWritable(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        assertThatThrownBy(() -> adapter(facade).isRequirementWritable(TENANT, REQUIREMENT))
                .isInstanceOf(NexoraException.class);

        assertThat(DegradationCollector.collected()).isEmpty();
    }

    // ── 读路径：降级 ───────────────────────────────────────────────────

    @Test
    @DisplayName("读路径批量读取失败：空映射并进入 degradations")
    void 读路径批量读取失败降级为空并记录降级() {
        bindRequest();
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        when(facade.findAllByIds(anyLong(), org.mockito.ArgumentMatchers.anyCollection()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        RequirementFacadeAdapter adapter = adapter(facade);
        assertThat(adapter.findAllByIdsQuietly(TENANT, List.of(REQUIREMENT))).isEmpty();

        assertThat(DegradationCollector.collected())
                .extracting(Degradation::impact)
                .containsExactly("REQUIREMENT_READ_FAILED");
        assertThat(adapter.degradations())
                .as("关联需求区为空时必须带降级记录，否则用户以为「这个任务本来就没关联需求」")
                .extracting(Degradation::impact)
                .contains("REQUIREMENT_READ_FAILED");
    }

    @Test
    @DisplayName("读路径查不到需求：空且不产生降级记录（反向断言）")
    void 查不到需求时不算降级() {
        bindRequest();
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        when(facade.findAllByIds(anyLong(), org.mockito.ArgumentMatchers.anyCollection()))
                .thenReturn(List.of());

        RequirementFacadeAdapter adapter = adapter(facade);
        assertThat(adapter.findAllByIdsQuietly(TENANT, List.of(REQUIREMENT))).isEmpty();
        assertThat(DegradationCollector.collected())
                .as("「这些需求确实不存在」是有效答案，记成降级会让每次正常查询都报警")
                .isEmpty();
        assertThat(adapter.degradations()).isEmpty();
    }

    @Test
    @DisplayName("读路径入参为空时短路，不调用门面")
    void 入参为空时短路() {
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        RequirementFacadeAdapter adapter = adapter(facade);

        assertThat(adapter.findAllByIdsQuietly(TENANT, null)).isEmpty();
        assertThat(adapter.findAllByIdsQuietly(TENANT, List.of())).isEmpty();
        verifyNoInteractions(facade);
    }

    // ── 装配期与合并 ───────────────────────────────────────────────────

    @Test
    @DisplayName("门面缺席：读降级、写 503")
    void 门面缺席时读降级写拒绝() {
        RequirementFacadeAdapter adapter = new RequirementFacadeAdapter(provider(null));

        assertThat(adapter.findAllByIdsQuietly(TENANT, List.of(REQUIREMENT))).isEmpty();
        assertThat(adapter.degradations())
                .extracting(Degradation::impact)
                .containsExactly("DEPENDENCY_UNAVAILABLE");

        assertThatThrownBy(() -> adapter.requireByIds(TENANT, List.of(REQUIREMENT)))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TaskApiErrorCode.API_DEPENDENCY_MISSING));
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
                .as("「整体缺席」与「这一次查询失败」是两类影响，共用 impact 会互相吞并")
                .extracting(Degradation::impact)
                .containsExactlyInAnyOrder("DEPENDENCY_UNAVAILABLE", "REQUIREMENT_READ_FAILED");
    }

    @Test
    @DisplayName("只返回 requirement 依赖的记录：别的模块的降级不得被夹带")
    void 不夹带其他依赖的降级记录() {
        bindRequest();
        RequirementFacadeAdapter adapter = new RequirementFacadeAdapter(provider(null));
        DegradationCollector.record(Degradation.of(
                "project", "VISIBLE_SCOPE_UNAVAILABLE", "项目模块的降级"));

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
        when(facade.isRequirementWritable(anyLong(), anyLong())).thenThrow(programmingError);

        assertThatThrownBy(() -> adapter(facade).isRequirementWritable(TENANT, REQUIREMENT))
                .as("只捕 DataAccessException：把 NPE 也翻成 503 会让真正的缺陷永远看不见")
                .isSameAs(programmingError);
    }

    @Test
    @DisplayName("正常返回不被包装，且滤掉 null 元素")
    void 正常返回不被包装() {
        RequirementQueryFacade facade = mock(RequirementQueryFacade.class);
        RequirementSnapshot one = snapshot(1L);
        RequirementSnapshot two = snapshot(2L);
        List<RequirementSnapshot> raw = new ArrayList<>();
        raw.add(one);
        raw.add(null);
        raw.add(two);
        when(facade.findAllByIds(anyLong(), org.mockito.ArgumentMatchers.anyCollection()))
                .thenReturn(raw);

        Map<Long, RequirementSnapshot> found =
                adapter(facade).requireByIds(TENANT, List.of(1L, 2L));

        assertThat(found).containsOnlyKeys(1L, 2L);
        assertThat(found.get(1L)).isSameAs(one);
    }
}
