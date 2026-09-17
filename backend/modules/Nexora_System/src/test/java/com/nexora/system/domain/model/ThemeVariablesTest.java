package com.nexora.system.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 主题变量白名单测试。
 *
 * <p>白名单是本模块唯一一处「安全边界」性质的校验：主题变量会被前端直接写进内联样式，
 * 放行任意键等于开放任意 CSS 注入（决策 D7 / D42）。因此它值得一组独立用例，
 * 而不是顺带在控制器测试里覆盖。
 */
class ThemeVariablesTest {

    @Test
    @DisplayName("白名单内的键通过，且取值被去空白")
    void 白名单内的键通过() {
        ThemeVariables variables = ThemeVariables.of(Map.of(
                "primaryColor", "  #111827  ", "borderRadius", "6px"));

        assertThat(variables.values())
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "primaryColor", "#111827", "borderRadius", "6px"));
    }

    @Test
    @DisplayName("白名单外的键被拒绝，错误码为 SYS_THEME_VARIABLE_NOT_ALLOWED")
    void 白名单外的键被拒绝() {
        assertThatThrownBy(() -> ThemeVariables.of(Map.of("backgroundImage", "url(x)")))
                .isInstanceOf(NexoraException.class)
                .extracting(thrown -> ((NexoraException) thrown).getErrorCode().code())
                .isEqualTo(SystemErrorCode.THEME_VARIABLE_NOT_ALLOWED.code());
    }

    @Test
    @DisplayName("CSS 注入尝试（自定义属性 / 分号拼接）同样被拒绝")
    void 注入尝试被拒绝() {
        assertThatThrownBy(() -> ThemeVariables.of(Map.of("--custom", "red")))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> ThemeVariables.of(Map.of("primaryColor;color", "red")))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("空值被丢弃：空串会把样式清空，而不是回落到设计基线")
    void 空值被丢弃() {
        Map<String, String> raw = new LinkedHashMap<>();
        raw.put("primaryColor", "#111827");
        raw.put("textColorBase", "   ");
        raw.put("textColor2", null);

        assertThat(ThemeVariables.of(raw).values()).containsExactlyEntriesOf(Map.of("primaryColor", "#111827"));
    }

    @Test
    @DisplayName("白名单恰好是前端 THEME_VARIABLE_KEYS 的五个键（防止前后端漂移）")
    void 白名单与前端一致() {
        assertThat(ThemeVariables.ALLOWED_KEYS).containsExactlyInAnyOrder(
                "primaryColor", "textColorBase", "textColor2", "borderColor", "borderRadius");
    }

    @Test
    @DisplayName("构造出的变量集合不可修改")
    void 变量集合不可修改() {
        ThemeVariables variables = ThemeVariables.of(Map.of("primaryColor", "#111827"));

        assertThatThrownBy(() -> variables.values().put("borderRadius", "4px"))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
