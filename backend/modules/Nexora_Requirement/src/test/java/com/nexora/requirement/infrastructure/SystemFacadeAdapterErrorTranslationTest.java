package com.nexora.requirement.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.system.api.CustomFieldDefinitionSnapshot;
import com.nexora.system.api.CustomFieldFacade;
import com.nexora.system.api.CustomFieldWriteFacade;
import com.nexora.system.api.DictionaryFacade;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * M04 门面调用失败时的错误翻译（04 §1.7.2 / §2.2）。
 *
 * <p>守的是「门面抛异常」这一分支——它此前完全没有处理：
 * 只判断了 Bean 是否存在，于是运行期调用失败会一路冒到全局处理器变成 500，
 * 而契约要求「M04 调用失败 → 503」。
 *
 * <p><strong>同样的分支在不同路径上方向相反</strong>，这正是本类要分开断言的原因：
 * <ul>
 *   <li>写路径（校验优先级 / 校验并写入自定义字段）：<strong>拒绝</strong>，503；</li>
 *   <li>读路径（标签、定义、取值）：<strong>降级</strong>为空，不抛异常。</li>
 * </ul>
 * 若把写路径也降级成空列表，「依赖挂了」会被报成「你填的字段不存在」（400），
 * 用户会去改一个本来正确的输入。
 *
 * <p><strong>业务异常必须原样上抛</strong>：M04 对取值格式/必填抛的是它自己的
 * {@code NexoraException}（400 类），包成 503 会把「值填错了」说成「服务挂了」。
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

    private static SystemFacadeAdapter emptyAdapter() {
        return new SystemFacadeAdapter(provider(null), provider(null), provider(null));
    }

    @Test
    void 字典读取出错时写路径按503拒绝并保留根因() {
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        DataAccessException failure = new DataAccessResourceFailureException("数据库连接中断");
        when(dictionary.items(anyLong(), anyString())).thenThrow(failure);

        assertThatThrownBy(() -> adapter(dictionary, null, null)
                .dictionaryItems(7L, "PRIORITY"))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode())
                            .isEqualTo(RequirementErrorCode.REQUIREMENT_DICTIONARY_UNAVAILABLE);
                    assertThat(error.getCause()).isSameAs(failure);
                    assertThat(error.getMessage()).contains("PRIORITY", "7");
                });
    }

    @Test
    void 字典类型不存在返回空列表时不算调用失败() {
        // 门面契约：类型不存在返回空列表（不是抛异常）。那是「租户没配」，
        // 必须继续走 400 非法优先级；翻译成 503 会把用户的输入问题说成服务故障。
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        when(dictionary.items(7L, "PRIORITY")).thenReturn(List.of());

        assertThat(adapter(dictionary, null, null).dictionaryItems(7L, "PRIORITY")).isEmpty();
    }

    @Test
    void 字典调用抛业务异常时原样上抛不包成503() {
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        NexoraException businessError =
                new NexoraException(ErrorCode.TENANT_REQUIRED, "缺少租户上下文");
        when(dictionary.items(anyLong(), anyString())).thenThrow(businessError);

        assertThatThrownBy(() -> adapter(dictionary, null, null).dictionaryItems(7L, "PRIORITY"))
                .isSameAs(businessError);
    }

    @Test
    void 编程错误不被翻译成503() {
        // 只捕 DataAccessException：编程错误（NPE、类型错误）必须原样暴露，
        // 否则会被伪装成「依赖不可用」，掩盖真正的 bug。
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        NullPointerException programmingError = new NullPointerException("字段名拼错");
        when(dictionary.items(anyLong(), anyString())).thenThrow(programmingError);

        assertThatThrownBy(() -> adapter(dictionary, null, null).dictionaryItems(7L, "PRIORITY"))
                .as("编程错误不应被当成依赖不可用")
                .isSameAs(programmingError);
    }

    @Test
    void 读路径标签与定义取值均降级为空而不抛() {
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        CustomFieldFacade read = mock(CustomFieldFacade.class);
        when(dictionary.labelOf(anyLong(), anyString(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("boom"));
        when(read.definitions(anyLong(), anyString())).thenThrow(new DataAccessResourceFailureException("boom"));
        when(read.values(anyLong(), anyString(), anyLong())).thenThrow(new DataAccessResourceFailureException("boom"));

        SystemFacadeAdapter adapter = adapter(dictionary, read, null);

        assertThat(adapter.dictionaryLabel(7L, "PRIORITY", "HIGH")).isEmpty();
        assertThat(adapter.customFieldDefinitions(7L, "requirement")).isEmpty();
        assertThat(adapter.customFieldValues(7L, "requirement", 9L)).isEmpty();
    }

    @Test
    void 写路径定义读取失败按503拒绝而当租户无字段时返回空列表() {
        CustomFieldFacade read = mock(CustomFieldFacade.class);
        when(read.definitions(7L, "requirement")).thenReturn(List.of());
        SystemFacadeAdapter adapter = adapter(null, read, null);

        assertThat(adapter.requireCustomFieldDefinitions(7L, "requirement")).isEmpty();

        DataAccessException failure = new DataAccessResourceFailureException("system 模块数据库不可用");
        when(read.definitions(8L, "requirement")).thenThrow(failure);
        assertThatThrownBy(() -> adapter.requireCustomFieldDefinitions(8L, "requirement"))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode())
                            .isEqualTo(RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE);
                    assertThat(error.getCause()).isSameAs(failure);
                });
    }

    @Test
    void 写入门面调用抛业务异常时原样上抛只翻译非业务异常() {
        CustomFieldWriteFacade write = mock(CustomFieldWriteFacade.class);
        NexoraException businessError =
                new NexoraException(ErrorCode.BAD_REQUEST, "字段为必填，不能为空");
        doThrow(businessError).when(write)
                .replaceValues(anyLong(), anyString(), anyLong(), anyMap());

        SystemFacadeAdapter adapter = adapter(null, null, write);
        assertThatThrownBy(() -> adapter.replaceCustomFieldValues(
                7L, "requirement", 9L, Map.of(1L, " "))).isSameAs(businessError);

        DataAccessException failure = new DataAccessResourceFailureException("写库失败");
        doThrow(failure).when(write)
                .replaceValues(anyLong(), anyString(), anyLong(), anyMap());
        assertThatThrownBy(() -> adapter.replaceCustomFieldValues(
                7L, "requirement", 9L, Map.of(1L, "x")))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode())
                            .isEqualTo(RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE);
                    assertThat(error.getCause()).isSameAs(failure);
                });
    }

    @Test
    void 门面Bean全部缺席时写路径拒绝读路径降级() {
        SystemFacadeAdapter adapter = emptyAdapter();

        assertThat(adapter.dictionaryItems(7L, "PRIORITY")).isEmpty();
        assertThat(adapter.customFieldDefinitions(7L, "requirement")).isEmpty();
        assertThat(adapter.customFieldValues(7L, "requirement", 9L)).isEmpty();
        assertThat(adapter.dictionaryLabel(7L, "PRIORITY", "HIGH")).isEmpty();

        assertThatThrownBy(adapter::requireDictionaryAvailable)
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(error.getErrorCode())
                        .isEqualTo(RequirementErrorCode.REQUIREMENT_DICTIONARY_UNAVAILABLE));
        assertThatThrownBy(() -> adapter.requireCustomFieldDefinitions(7L, "requirement"))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(error.getErrorCode())
                        .isEqualTo(RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE));
    }

    @Test
    void 正常返回不被包装() {
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        when(dictionary.items(7L, "PRIORITY")).thenReturn(List.of());
        CustomFieldFacade read = mock(CustomFieldFacade.class);
        List<CustomFieldDefinitionSnapshot> definitions = List.of();
        when(read.definitions(7L, "requirement")).thenReturn(definitions);

        SystemFacadeAdapter adapter = adapter(dictionary, read, null);
        assertThat(adapter.dictionaryItems(7L, "PRIORITY")).isEmpty();
        assertThat(adapter.requireCustomFieldDefinitions(7L, "requirement")).isSameAs(definitions);
    }

    @Test
    void 读路径运行期失败会体现在degradations里() {
        // 这是本轮补的核心：门面 Bean 存在（装配期正常），但调用抛数据访问异常。
        // 修复前 degradations() 会返回空，前端收到「没有标签/没有字段」却没有提示。
        bindRequest();
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        when(dictionary.labelOf(anyLong(), anyString(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        SystemFacadeAdapter adapter = adapter(dictionary, null, null);
        assertThat(adapter.dictionaryLabel(7L, "PRIORITY", "HIGH")).isEmpty();

        assertThat(DegradationCollector.collected())
                .extracting(Degradation::dependency)
                .containsExactly("system");
        assertThat(adapter.degradations())
                .as("降级必须被带进响应，否则前端看到空白却不知道为什么")
                .extracting(Degradation::dependency)
                .contains("system");
    }

    @Test
    void 装配期降级与运行期降级合并后不重复() {
        bindRequest();
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        when(dictionary.labelOf(anyLong(), anyString(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        // Bean 缺失（装配期） + 本次调用失败（运行期）——仍只应有一条 system 记录
        SystemFacadeAdapter missing = emptyAdapter();
        assertThat(missing.degradations()).hasSize(1);

        SystemFacadeAdapter adapter = adapter(dictionary, null, null);
        adapter.dictionaryLabel(7L, "PRIORITY", "HIGH");
        assertThat(adapter.degradations())
                .as("装配期「整体不可用」与运行期「标签读失败」是两类影响，"
                        + "必须各自保留；同键重复才去重")
                .extracting(Degradation::impact)
                .containsExactlyInAnyOrder("DEPENDENCY_UNAVAILABLE", "PRIORITY_LABEL_READ_FAILED");
    }

    @Test
    void 标签失败与字段失败各自保留不被去重吞并() {
        // 审查发现的缺陷：三处 record 原本共用 system|DEPENDENCY_UNAVAILABLE，
        // putIfAbsent 会让「标签读不到」和「字段读不到」只留下先发生的那条，
        // 提示内容取决于调用顺序。现在按 impact 区分。
        bindRequest();
        DictionaryFacade dictionary = mock(DictionaryFacade.class);
        CustomFieldFacade read = mock(CustomFieldFacade.class);
        when(dictionary.labelOf(anyLong(), anyString(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("标签库失败"));
        when(read.definitions(anyLong(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("字段库失败"));

        SystemFacadeAdapter adapter = adapter(dictionary, read, null);
        adapter.dictionaryLabel(7L, "PRIORITY", "HIGH");
        adapter.customFieldDefinitions(7L, "requirement");

        assertThat(DegradationCollector.collected())
                .as("两类失败都要保留，不能被去重合并成一条")
                .extracting(Degradation::impact)
                .containsExactlyInAnyOrder(
                        "PRIORITY_LABEL_READ_FAILED", "CUSTOM_FIELD_READ_FAILED");
    }
}
