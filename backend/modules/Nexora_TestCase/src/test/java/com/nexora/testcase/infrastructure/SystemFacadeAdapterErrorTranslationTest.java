package com.nexora.testcase.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.system.api.DictionaryFacade;
import com.nexora.system.api.DictionaryItemSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import org.junit.jupiter.api.AfterEach;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessResourceFailureException;

/**
 * M04 字典门面调用失败时的降级（测试用例模块）。
 *
 * <p>该适配器只服务<strong>读</strong>路径（优先级标签），因此两处都必须是降级：
 * 标签是展示增强，字典抖动不该让用例列表整页 500 或返回 503。
 * 契约 §2.2 的「依赖不可用 → 503」约束的是写操作。
 *
 * <p>只捕 {@code DataAccessException}（checkstyle 禁 {@code catch RuntimeException}）。
 */
class SystemFacadeAdapterErrorTranslationTest {

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static void bindRequest() {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest()));
    }

    private static <T> ObjectProvider<T> provider(T value) {
        @SuppressWarnings("unchecked")
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }

    @Test
    void 单条标签解析失败降级为空而不抛() {
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        when(dictionary.labelOf(anyLong(), anyString(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("库不可用"));

        assertThat(new SystemFacadeAdapter(provider(dictionary)).priorityLabel(7L, "HIGH")).isEmpty();
    }

    @Test
    void 批量标签读取失败降级为空映射() {
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        when(dictionary.items(anyLong(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("库不可用"));

        assertThat(new SystemFacadeAdapter(provider(dictionary)).priorityLabels(7L)).isEmpty();
    }

    @Test
    void 编程错误不被吞掉() {
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        NullPointerException programmingError = new NullPointerException("拼写错误");
        when(dictionary.items(anyLong(), anyString())).thenThrow(programmingError);

        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> new SystemFacadeAdapter(provider(dictionary)).priorityLabels(7L))
                .isSameAs(programmingError);
    }

    @Test
    void 正常返回时按启用项建索引且跳过停用与空元素() {
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        when(dictionary.items(7L, SystemFacadeAdapter.DICTIONARY_PRIORITY)).thenReturn(List.of(
                new DictionaryItemSnapshot(1L, "HIGH", "高", "1", 0, true),
                new DictionaryItemSnapshot(2L, "LOW", "低", "2", 0, false)));

        assertThat(new SystemFacadeAdapter(provider(dictionary)).priorityLabels(7L))
                .containsExactlyEntriesOf(java.util.Map.of("HIGH", "高"));
    }

    @Test
    void 读路径运行期失败会体现在degradations里() {
        bindRequest();
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        when(dictionary.items(anyLong(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        SystemFacadeAdapter adapter = new SystemFacadeAdapter(provider(dictionary));
        assertThat(adapter.priorityLabels(7L)).isEmpty();

        assertThat(adapter.degradations())
                .as("批量标签降级后必须能告诉前端为什么是空的")
                .extracting(Degradation::dependency)
                .contains("system");
    }
}
