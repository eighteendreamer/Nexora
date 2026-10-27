package com.nexora.requirement.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.RequirementPriority;
import com.nexora.system.api.DictionaryItemSnapshot;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 写路径的优先级字典成员判定；字典可用性与503翻译属于调用方，不在本类验证。
 *
 * <p>使用启用项，不替未明确的停用项写入策略作决定；也不证明租户字典加载或读路径降级。
 */
class RequirementPriorityValidatorTest {

    private final RequirementPriorityValidator validator = new RequirementPriorityValidator();

    private static DictionaryItemSnapshot item(String code, String label, String value) {
        return new DictionaryItemSnapshot(1L, code, label, value, 0, true);
    }

    @Test
    void 优先级为空时无需任何字典项() {
        assertThatCode(() -> validator.requireValid(null, null)).doesNotThrowAnyException();
        assertThatCode(() -> validator.requireValid(null, List.of())).doesNotThrowAnyException();
        assertThatCode(() -> validator.requireValid(null, List.of(item("HIGH", "高", "1"))))
                .doesNotThrowAnyException();
    }

    @Test
    void 编码存在时允许而不要求展示值等于编码() {
        RequirementPriority priority = new RequirementPriority("HIGH");

        assertThatCode(() -> validator.requireValid(priority, List.of(item("HIGH", "高优先级", "1"))))
                .doesNotThrowAnyException();
    }

    @Test
    void 匹配项在末尾且前面含空元素时仍允许() {
        List<DictionaryItemSnapshot> items = Arrays.asList(
                null, item("LOW", "低", "3"), item(null, "空编码", "0"), item("HIGH", "高", "1"));

        assertThatCode(() -> validator.requireValid(new RequirementPriority("HIGH"), items))
                .doesNotThrowAnyException();
    }

    @Test
    void 字典列表为空或缺失均返回非法优先级而非依赖不可用() {
        RequirementPriority priority = new RequirementPriority("HIGH");

        assertInvalid(priority, null);
        assertInvalid(priority, List.of());
    }

    @Test
    void 只有空元素或空编码不能误放行也不能产生空指针() {
        assertInvalid(new RequirementPriority("HIGH"), Arrays.asList(null, item(null, "高", "1")));
    }

    @Test
    void 展示标签相同但编码不同仍拒绝() {
        assertInvalid(new RequirementPriority("HIGH"), List.of(item("LOW", "HIGH", "3")));
    }

    @Test
    void 展示值相同但编码不同仍拒绝() {
        assertInvalid(new RequirementPriority("HIGH"), List.of(item("LOW", "低", "HIGH")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"high", "High", "HIGH_1"})
    void 编码必须精确匹配而不忽略大小写或接受前缀(String dictionaryCode) {
        assertInvalid(new RequirementPriority("HIGH"), List.of(item(dictionaryCode, "高", "1")));
    }

    @Test
    void 格式合法的自定义编码按本次字典判定而非硬编码预置优先级() {
        RequirementPriority priority = new RequirementPriority("tenant-P_1");

        assertThatCode(() -> validator.requireValid(priority, List.of(item("tenant-P_1", "自定义", "x"))))
                .doesNotThrowAnyException();
        assertInvalid(priority, List.of(item("HIGH", "高", "1")));
    }

    @Test
    void 相同实例逐次按当前字典判定不缓存上次结果() {
        RequirementPriority high = new RequirementPriority("HIGH");
        List<DictionaryItemSnapshot> highItems = List.of(item("HIGH", "高", "1"));

        validator.requireValid(high, highItems);
        assertInvalid(high, List.of(item("LOW", "低", "3")));
        assertInvalid(new RequirementPriority("LOW"), highItems);
        assertThatCode(() -> validator.requireValid(high, highItems)).doesNotThrowAnyException();
    }

    private void assertInvalid(RequirementPriority priority, List<DictionaryItemSnapshot> items) {
        assertThatThrownBy(() -> validator.requireValid(priority, items))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode()).isEqualTo(RequirementErrorCode.REQUIREMENT_PRIORITY_INVALID);
                    assertThat(error.getMessage()).contains(priority.code(), "PRIORITY");
                });
    }
}
