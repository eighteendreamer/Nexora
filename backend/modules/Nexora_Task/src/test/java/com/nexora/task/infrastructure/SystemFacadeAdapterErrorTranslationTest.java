package com.nexora.task.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.api.CustomFieldFacade;
import com.nexora.system.api.CustomFieldWriteFacade;
import com.nexora.system.api.DictionaryFacade;
import com.nexora.task.api.TaskApiErrorCode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import org.junit.jupiter.api.AfterEach;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;

/**
 * M04 门面调用失败时的错误翻译（任务模块）。
 *
 * <p>守的是「门面抛异常」这一分支：此前只判断 Bean 是否存在，
 * 运行期调用失败会一路冒到全局处理器变成 500，而契约要求
 * 依赖不可用返回 {@code TASK_API_DEPENDENCY_MISSING}（503）。
 *
 * <p><strong>两个方向必须分开</strong>：
 * <ul>
 *   <li>写路径（{@code dictionaryItems}、{@code replaceCustomFieldValues}）：拒绝，503；</li>
 *   <li>读路径（{@code priorityLabel}、{@code customFieldDefinitions}、{@code customFieldValues}）：降级为空。</li>
 * </ul>
 * 读路径若也拒绝，一次字典抖动会让整个任务列表 503。
 *
 * <p>只捕 {@code DataAccessException}：项目禁止 {@code catch RuntimeException}
 * （checkstyle IllegalCatch），且把业务错误包成 503 会掩盖真实原因。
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

    private static SystemFacadeAdapter adapter(
            DictionaryFacade dictionary, CustomFieldFacade read, CustomFieldWriteFacade write) {
        return new SystemFacadeAdapter(provider(dictionary), provider(read), provider(write));
    }

    @Test
    void 字典读取出错时写路径按503拒绝并保留根因() {
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        DataAccessException failure = new DataAccessResourceFailureException("库不可用");
        when(dictionary.items(anyLong(), anyString())).thenThrow(failure);

        assertThatThrownBy(() -> adapter(dictionary, null, null).dictionaryItems(7L, "PRIORITY"))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode()).isEqualTo(TaskApiErrorCode.API_DEPENDENCY_MISSING);
                    assertThat(error.getCause()).isSameAs(failure);
                });
    }

    @Test
    void 字典类型不存在返回空列表时不算调用失败() {
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        when(dictionary.items(7L, "PRIORITY")).thenReturn(List.of());

        assertThat(adapter(dictionary, null, null).dictionaryItems(7L, "PRIORITY")).isEmpty();
    }

    @Test
    void 编程错误不被翻译成503() {
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        NullPointerException programmingError = new NullPointerException("拼写错误");
        when(dictionary.items(anyLong(), anyString())).thenThrow(programmingError);

        assertThatThrownBy(() -> adapter(dictionary, null, null).dictionaryItems(7L, "PRIORITY"))
                .isSameAs(programmingError);
    }

    @Test
    void 读路径标签与自定义字段均降级为空() {
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        CustomFieldFacade read = mock(CustomFieldFacade.class);
        when(dictionary.labelOf(anyLong(), anyString(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("boom"));
        when(read.definitions(anyLong(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("boom"));
        when(read.values(anyLong(), anyString(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        SystemFacadeAdapter adapter = adapter(dictionary, read, null);

        assertThat(adapter.priorityLabel(7L, "HIGH")).isEmpty();
        assertThat(adapter.customFieldDefinitions(7L)).isEmpty();
        assertThat(adapter.customFieldValues(7L, 9L)).isEmpty();
    }

    @Test
    void 写入门面非业务异常翻译为503而业务异常原样上抛() {
        CustomFieldWriteFacade write = mock(CustomFieldWriteFacade.class);
        NexoraException businessError = new NexoraException(
                TaskApiErrorCode.API_DEPENDENCY_MISSING, "字段为必填");
        doThrow(businessError).when(write)
                .replaceValues(anyLong(), anyString(), anyLong(), anyMap());

        SystemFacadeAdapter adapter = adapter(null, null, write);
        assertThatThrownBy(() -> adapter.replaceCustomFieldValues(7L, 9L, Map.of(1L, " ")))
                .isSameAs(businessError);

        DataAccessException failure = new DataAccessResourceFailureException("写库失败");
        doThrow(failure).when(write)
                .replaceValues(anyLong(), anyString(), anyLong(), anyMap());
        assertThatThrownBy(() -> adapter.replaceCustomFieldValues(7L, 9L, Map.of(1L, "x")))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode()).isEqualTo(TaskApiErrorCode.API_DEPENDENCY_MISSING);
                    assertThat(error.getCause()).isSameAs(failure);
                });
    }

    @Test
    void 门面Bean缺席时读降级写拒绝() {
        SystemFacadeAdapter adapter = new SystemFacadeAdapter(
                provider(null), provider(null), provider(null));

        assertThat(adapter.dictionaryItems(7L, "PRIORITY")).isEmpty();
        assertThat(adapter.priorityLabel(7L, "HIGH")).isEmpty();
        assertThat(adapter.customFieldDefinitions(7L)).isEmpty();
        assertThat(adapter.customFieldValues(7L, 9L)).isEmpty();

        assertThatThrownBy(adapter::requireDictionaryAvailable)
                .isInstanceOf(NexoraException.class);
    }

    @Test
    void 读路径运行期失败会体现在degradations里() {
        bindRequest();
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        when(dictionary.labelOf(anyLong(), anyString(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        SystemFacadeAdapter adapter = adapter(dictionary, null, null);
        assertThat(adapter.priorityLabel(7L, "HIGH")).isEmpty();

        assertThat(adapter.degradations())
                .as("降级必须被带进响应，否则前端看到空白却不知道为什么")
                .extracting(Degradation::dependency)
                .contains("system");
    }

    @Test
    void 装配期与运行期降级合并后不重复() {
        bindRequest();
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        when(dictionary.labelOf(anyLong(), anyString(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        SystemFacadeAdapter missing = new SystemFacadeAdapter(
                provider(null), provider(null), provider(null));
        assertThat(missing.degradations()).hasSize(1);

        SystemFacadeAdapter adapter = adapter(dictionary, null, null);
        adapter.priorityLabel(7L, "HIGH");
        assertThat(adapter.degradations())
                .as("装配期「整体不可用」与运行期「标签读失败」是两类影响，必须各自保留")
                .extracting(Degradation::impact)
                .containsExactlyInAnyOrder("DEPENDENCY_UNAVAILABLE", "PRIORITY_LABEL_READ_FAILED");
    }
}
