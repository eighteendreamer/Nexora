package com.nexora.ai.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * M22 上下文预算（{@code 09} 用例 2203–2204）。
 *
 * <p>⚠️ 本类的两个断言都在防「静默截断」这一类缺陷：
 * ① 计数按 code point（否则 emoji 被算两次）；
 * ② 超限**抛错**（而不是截断后继续）。
 */
@DisplayName("M22 上下文预算：按 code point 计数 + 超限报错（不截断）")
class PromptBudgetTest {

    @Test
    @DisplayName("⚠️ 2203 emoji 算 1 个字符（String.length 会算 2）")
    void 按codePoint计数() {
        String emoji = "😀"; // 一个 code point，两个 UTF-16 单元
        assertThat(emoji.length()).as("前提：char 数是 2").isEqualTo(2);
        assertThat(PromptBudget.count(emoji)).as("code point 数是 1").isEqualTo(1);
    }

    @Test
    void 空值与null() {
        assertThat(PromptBudget.count(null)).isZero();
        assertThat(PromptBudget.count("")).isZero();
    }

    @Test
    @DisplayName("⚠️ 2204 超限抛 AI_CONTEXT_TOO_LARGE（不是截断后继续）")
    void 超限报错() {
        String text = "a".repeat(11);
        assertThatThrownBy(() -> PromptBudget.requireWithin(text, 10))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .as("必须是 AI_CONTEXT_TOO_LARGE —— 前端据此显示「删减后重试」")
                        .isEqualTo(AiErrorCode.AI_CONTEXT_TOO_LARGE));
    }

    @Test
    void 刚好等于上限通过() {
        PromptBudget.requireWithin("a".repeat(10), 10);
    }

    @Test
    @DisplayName("⚠️ joinWithin 校验的是**总量**（分开各 60% 合起来会 120%）")
    void 合并后校验总量() {
        String first = "a".repeat(60);
        String second = "b".repeat(60);
        assertThatThrownBy(() -> PromptBudget.joinWithin(100, first, second))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    void 合并时跳过空段() {
        String joined = PromptBudget.joinWithin(100, "a", null, "  ", "b");
        assertThat(joined).isEqualTo("a\n\nb");
    }
}
