package com.nexora.cicd.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.cicd.domain.model.PipelineTriggers;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** {@link WebhookEventMatcher} 与 {@link LogSanitizer} 的单元测试（{@code 09} §3.7 + §4.2 的纯函数部分）。 */
class WebhookAndSanitizerTest {

    @Nested
    @DisplayName("WebhookEventMatcher（事件 + 分支）")
    class 匹配器 {

        private final PipelineTriggers.WebhookTriggers pushMain =
                new PipelineTriggers.WebhookTriggers(List.of("push"), List.of("main"));
        private final PipelineTriggers.WebhookTriggers anyBranch =
                new PipelineTriggers.WebhookTriggers(List.of("push"), null);

        @Test
        void 事件命中_分支命中() {
            assertThat(WebhookEventMatcher.matches(pushMain, "push", "main")).isTrue();
        }

        @Test
        void 事件不命中() {
            assertThat(WebhookEventMatcher.matches(pushMain, "tag", "main")).isFalse();
        }

        @Test
        void 分支不命中_或未解析出分支() {
            assertThat(WebhookEventMatcher.matches(pushMain, "push", "dev")).isFalse();
            assertThat(WebhookEventMatcher.matches(pushMain, "push", null)).isFalse();
        }

        @Test
        void branches为空_全部分支() {
            assertThat(WebhookEventMatcher.matches(anyBranch, "push", "anything")).isTrue();
            assertThat(WebhookEventMatcher.matches(anyBranch, "push", null)).isTrue();
        }

        @Test
        void webhook未配置或事件缺失_不匹配() {
            assertThat(WebhookEventMatcher.matches(null, "push", "main")).isFalse();
            assertThat(WebhookEventMatcher.matches(pushMain, null, "main")).isFalse();
        }

        @Test
        void ref解析_只认refs_heads前缀() {
            assertThat(WebhookEventMatcher.parseBranch("refs/heads/main")).isEqualTo("main");
            assertThat(WebhookEventMatcher.parseBranch("refs/heads/feature/login")).isEqualTo("feature/login");
            assertThat(WebhookEventMatcher.parseBranch("refs/tags/v1.0")).isNull();
            assertThat(WebhookEventMatcher.parseBranch("main")).isNull();
            assertThat(WebhookEventMatcher.parseBranch(null)).isNull();
        }
    }

    @Nested
    @DisplayName("LogSanitizer（脱敏 + UTF-8 截断）")
    class 净化器 {

        @Test
        void 脱敏_原值替换为掩码_多处全替() {
            String output = "token=abc123 and again abc123";
            assertThat(LogSanitizer.redact(output, List.of("abc123")))
                    .isEqualTo("token=*** and again ***");
        }

        @Test
        void 脱敏_多个秘密_与空集合() {
            assertThat(LogSanitizer.redact("aXbY", List.of("X", "Y"))).isEqualTo("a***b***");
            assertThat(LogSanitizer.redact("untouched", List.of())).isEqualTo("untouched");
            assertThat(LogSanitizer.redact("untouched", null)).isEqualTo("untouched");
        }

        @Test
        void 截断_未超限原样返回() {
            assertThat(LogSanitizer.truncateUtf8("hello", 10)).isEqualTo("hello");
            assertThat(LogSanitizer.truncateUtf8("hello", 0)).isEqualTo("hello");
        }

        @Test
        void 截断_按字节且不产出非法序列() {
            String chinese = "中文中文中文"; // 每字 3 字节
            String cut = LogSanitizer.truncateUtf8(chinese, 8);
            assertThat(cut.getBytes(StandardCharsets.UTF_8).length).isLessThanOrEqualTo(8);
            assertThat(chinese).startsWith(cut);

            String emoji = "😀😀😀"; // 每个 4 字节（2 个 char 的代理对）
            String emojiCut = LogSanitizer.truncateUtf8(emoji, 7);
            // ⚠️⚠️ 只断言「字节数 ≤ 7」是**假绿**：半个代理对正好编码成 1 字节（'?'），
            //    也能通过。必须断言「往返无损」—— 那才等价于「没有切出半个字符」。
            //    （TD-17 上提时实测：旧实现按 char 累加，上限落在代理对中间时确实会切半个。）
            assertThat(emojiCut.getBytes(StandardCharsets.UTF_8).length).isLessThanOrEqualTo(7);
            assertThat(new String(emojiCut.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8))
                    .as("截断结果必须能无损往返（不能是半个字符）")
                    .isEqualTo(emojiCut);
            assertThat(emojiCut.codePoints().noneMatch(cp -> Character.isSurrogate((char) cp)))
                    .isTrue();
            // 上限 7 只放得下 1 个 emoji（4 字节），第 2 个会超
            assertThat(emojiCut).isEqualTo("😀");
        }
    }
}
