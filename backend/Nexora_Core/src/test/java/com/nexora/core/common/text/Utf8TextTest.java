package com.nexora.core.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link Utf8Text} 的单元测试（{@code ROADMAP} TD-17 的验收）。
 *
 * <p>⚠️ 断言口径是<strong>字节</strong>而不是字符数 —— 这正是本类存在的理由。
 */
class Utf8TextTest {

    @Test
    @DisplayName("未超限时原样返回（同一个实例 —— 常见路径不复制）")
    void 未超限原样返回() {
        String text = "hello";
        assertThat(Utf8Text.truncate(text, 5)).isSameAs(text);
        assertThat(Utf8Text.truncate(text, 100)).isSameAs(text);
    }

    @Test
    @DisplayName("null → 空串（不返回 null，调用方不必判空）")
    void null返回空串() {
        assertThat(Utf8Text.truncate(null, 10)).isEmpty();
    }

    @Test
    @DisplayName("maxBytes ≤ 0 视为不限制")
    void 非正上限不限制() {
        String text = "abcdef";
        assertThat(Utf8Text.truncate(text, 0)).isSameAs(text);
        assertThat(Utf8Text.truncate(text, -1)).isSameAs(text);
    }

    @Test
    @DisplayName("⚠️ 中文按字节截断（一个汉字 3 字节）—— 不是按 char 数")
    void 中文按字节截断() {
        String text = "中文测试";           // 12 字节
        String truncated = Utf8Text.truncate(text, 7);
        // 7 字节只放得下 2 个汉字（6 字节），第 3 个汉字会超
        assertThat(truncated).isEqualTo("中文");
        assertThat(truncated.getBytes(StandardCharsets.UTF_8).length).isLessThanOrEqualTo(7);
    }

    @Test
    @DisplayName("⚠️ 不切断代理对（emoji 是 4 字节 / 2 个 char —— 按 code point 切）")
    void 不切断代理对() {
        String text = "😀😀";               // 每个 4 字节，共 8 字节
        // 上限 5：第 1 个 emoji 占 4 字节（放得下），第 2 个会到 8 > 5 → 停
        String truncated = Utf8Text.truncate(text, 5);
        assertThat(truncated).isEqualTo("😀");
        // ⚠️ 关键断言：结果里不能有**孤立代理**（那正是旧实现切半个字符的形态）
        assertThat(truncated.codePoints().noneMatch(codePoint -> Character.isSurrogate((char) codePoint)))
                .isTrue();
        assertThat(new String(truncated.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8))
                .as("截断结果必须能无损往返")
                .isEqualTo(truncated);
    }

    @Test
    @DisplayName("⚠️ 上限落在代理对中间时也不切半个（旧实现会在这里产出非法 UTF-8）")
    void 上限落在代理对中间() {
        // "😀" 占 4 字节：上限 1/2/3 都放不下它 → 结果必须是空串（而不是半个字符）
        for (int limit = 1; limit <= 3; limit++) {
            String truncated = Utf8Text.truncate("😀", limit);
            assertThat(truncated).as("上限 %d 时放不下一个 emoji", limit).isEmpty();
        }
        // 上限 4 刚好放得下
        assertThat(Utf8Text.truncate("😀", 4)).isEqualTo("😀");
    }

    @Test
    @DisplayName("截断结果永远是合法 UTF-8（逐字节往返一致）")
    void 截断结果合法() {
        String text = "a中😀b文";
        for (int limit = 1; limit <= 20; limit++) {
            String truncated = Utf8Text.truncate(text, limit);
            byte[] bytes = truncated.getBytes(StandardCharsets.UTF_8);
            assertThat(new String(bytes, StandardCharsets.UTF_8))
                    .as("上限 %d 时截断结果必须能无损往返", limit)
                    .isEqualTo(truncated);
            assertThat(bytes.length).isLessThanOrEqualTo(limit);
        }
    }
}
