package com.nexora.notification.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link TemplateRenderer}（{@code 09-test-plan.md} §3.4 与 §七 不变式 3）。
 *
 * <p>⚠️ 两条<strong>看似矛盾</strong>的规则必须同时成立（{@code 02} §2.4）：
 * <ol>
 *   <li><strong>渲染器</strong>：未声明的占位符<strong>原样保留、不报错</strong>
 *       （{@code 01} D104）—— 报错会让「模板里多写了一个 {@code $}」变成投递失败；</li>
 *   <li><strong>聚合</strong>：渲染后的正文<strong>不得残留 {@code ${}}</strong>
 *       —— 否则用户会收到「尊敬的 ${name}」。</li>
 * </ol>
 * 渲染器<strong>不报错</strong>是为了让聚合能给出<strong>可读的 400</strong>。
 */
class TemplateRendererTest {

    @Test
    @DisplayName("简单替换：声明的变量被替换，其余文本原样保留")
    void 简单替换() {
        TemplateRenderer.Rendered rendered =
                TemplateRenderer.render("你好 ${name}，${content}", Map.of("name", "张三", "content", "今晚维护"));

        assertThat(rendered.text()).isEqualTo("你好 张三，今晚维护");
        assertThat(rendered.complete()).isTrue();
        assertThat(rendered.missingVariables()).isEmpty();
    }

    @Test
    @DisplayName("⚠️ 未声明的占位符**原样保留**（不报错、不替换成空）")
    void 未声明变量原样保留() {
        TemplateRenderer.Rendered rendered =
                TemplateRenderer.render("你好 ${name}，${content}", Map.of("name", "张三"));

        // 保留 —— 不变成「你好 张三，」（残句）
        assertThat(rendered.text()).isEqualTo("你好 张三，${content}");
        assertThat(rendered.complete()).isFalse();
        assertThat(rendered.missingVariables()).containsExactly("content");
        assertThat(rendered.missingSummary()).isEqualTo("content");
    }

    @Test
    @DisplayName("⚠️⚠️ 变量值里含 `$` 不抛错也不损坏（appendReplacement 的 quoteReplacement 陷阱）")
    void 值里的美元符号() {
        // ⚠️ 不加 quoteReplacement 时，appendReplacement 会把 `$1` 当分组引用
        //    → 抛 IllegalArgumentException 或产出错乱文本。
        TemplateRenderer.Rendered rendered =
                TemplateRenderer.render("价格 ${price}，折扣 ${price}", Map.of("price", "$100"));

        assertThat(rendered.text()).isEqualTo("价格 $100，折扣 $100");
        assertThat(rendered.complete()).isTrue();
    }

    @Test
    @DisplayName("⚠️⚠️ 变量值里含 `$1` 与反斜杠同样安全（那是分组引用与转义的语法）")
    void 值里的分组引用语法() {
        TemplateRenderer.Rendered rendered =
                TemplateRenderer.render("路径 ${path}", Map.of("path", "C:\\temp\\$1"));

        assertThat(rendered.text()).isEqualTo("路径 C:\\temp\\$1");
    }

    @Test
    @DisplayName("⚠️ 值里的 `${other}` **不会被二次渲染**（单趟扫描）")
    void 不做二次渲染() {
        TemplateRenderer.Rendered rendered =
                TemplateRenderer.render("${a}", Map.of("a", "${b}", "b", "boom"));

        // 只扫一趟：a 的值原样写入，不会再去替换里面的 ${b}
        assertThat(rendered.text()).isEqualTo("${b}");
    }

    @Test
    @DisplayName("空变量表：全部占位符原样保留，且全部报为缺失")
    void 空变量表() {
        TemplateRenderer.Rendered rendered = TemplateRenderer.render("${a}-${b}", Map.of());

        assertThat(rendered.text()).isEqualTo("${a}-${b}");
        assertThat(rendered.missingVariables()).containsExactly("a", "b");
    }

    @Test
    @DisplayName("⚠️ 缺失变量按**出现顺序**报告（便于定位）且去重")
    void 缺失变量顺序与去重() {
        TemplateRenderer.Rendered rendered = TemplateRenderer.render("${b} ${a} ${b}", Map.of());

        assertThat(rendered.missingVariables()).containsExactly("b", "a");
    }

    @Test
    @DisplayName("⚠️ 只有形如 ${name} 的才是占位符（裸 $ / ${} / ${1a} 都不算）")
    void 只认标识符形状的占位符() {
        TemplateRenderer.Rendered rendered =
                TemplateRenderer.render("$100 与 ${} 与 ${1a} 与 ${ok}", Map.of("ok", "V"));

        assertThat(rendered.text()).isEqualTo("$100 与 ${} 与 ${1a} 与 V");
        assertThat(rendered.complete()).isTrue();
    }

    @Test
    @DisplayName("declaredVariables：按出现顺序取出全部变量名（供界面提示）")
    void 取出声明的变量() {
        assertThat(TemplateRenderer.declaredVariables("${b} ${a} ${b}"))
                .containsExactly("b", "a");
        assertThat(TemplateRenderer.declaredVariables("没有变量")).isEmpty();
    }

    @Test
    @DisplayName("⚠️ null 入参被拒（不是静默产出空文本）")
    void 空入参被拒() {
        assertThatThrownBy(() -> TemplateRenderer.render(null, Map.of()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> TemplateRenderer.render("x", null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> TemplateRenderer.declaredVariables(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("⚠️ 结果对象防御性不可变（改原 Map 不影响已渲染的结果）")
    void 结果不可变() {
        Map<String, String> mutable = new LinkedHashMap<>();
        mutable.put("a", "1");
        TemplateRenderer.Rendered rendered = TemplateRenderer.render("${a}", mutable);

        mutable.put("a", "2");

        assertThat(rendered.text()).isEqualTo("1");
        assertThatThrownBy(() -> rendered.missingVariables().add("x"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("⚠️ 空值字符串是合法值（不是「缺失」）—— 与 null 区分开")
    void 空串是合法值() {
        TemplateRenderer.Rendered rendered = TemplateRenderer.render("[${a}]", Map.of("a", ""));

        assertThat(rendered.text()).isEqualTo("[]");
        assertThat(rendered.complete()).isTrue();
    }
}
