package com.nexora.ai.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * M22 值对象（{@code 09} 用例 2200–2202 / 2215）。
 *
 * <p>⚠️ 这些断言看起来「只是形状」，但它们是**库层 CHECK 的领域侧对应面**：
 * 两边不一致时，要么库里出现领域层认为非法的值，要么领域层放行了库会拒的值
 * （后者表现为「接口 500」而不是「参数错」）。
 */
@DisplayName("M22 值对象：编码 / 基地址 / 模型名 / 密钥 / 摘要 / 用量")
class AiValueObjectsTest {

    @Nested
    @DisplayName("2200 ProviderCode")
    class ProviderCodeTest {

        @Test
        void 合法编码() {
            assertThat(ProviderCode.of("openai-main").value()).isEqualTo("openai-main");
            assertThat(ProviderCode.of("ab").value()).isEqualTo("ab");
        }

        @Test
        void 大写被拒() {
            assertThatThrownBy(() -> ProviderCode.of("OpenAI"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 单字符被拒() {
            // ⚠️ 库层正则 {1,31} 是闭区间：'a' 不满足（总长 2–32），这里必须一致
            assertThatThrownBy(() -> ProviderCode.of("a")).isInstanceOf(NexoraException.class);
        }

        @Test
        void 下划线被拒() {
            assertThatThrownBy(() -> ProviderCode.of("a_b")).isInstanceOf(NexoraException.class);
        }

        @Test
        void 空值被拒() {
            assertThatThrownBy(() -> ProviderCode.of(null)).isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("2201 BaseUrl")
    class BaseUrlTest {

        @Test
        void 合法() {
            assertThat(BaseUrl.of("https://api.openai.com/v1").value())
                    .isEqualTo("https://api.openai.com/v1");
            assertThat(BaseUrl.of("http://127.0.0.1:11434/v1").value())
                    .isEqualTo("http://127.0.0.1:11434/v1");
        }

        @Test
        @DisplayName("⚠️ 以 / 结尾被拒（拼路径会出 //，某些网关 404）")
        void 尾斜杠被拒() {
            assertThatThrownBy(() -> BaseUrl.of("https://api.openai.com/v1/"))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("不能以 / 结尾");
        }

        @Test
        void 非http协议被拒() {
            assertThatThrownBy(() -> BaseUrl.of("ftp://x.com")).isInstanceOf(NexoraException.class);
        }

        @Test
        void 拼接路径() {
            assertThat(BaseUrl.of("https://x.com/v1").chatCompletionsUrl())
                    .isEqualTo("https://x.com/v1/chat/completions");
        }
    }

    @Nested
    @DisplayName("2201b ModelName")
    class ModelNameTest {

        @Test
        void 合法() {
            assertThat(ModelName.of("gpt-4o-mini").value()).isEqualTo("gpt-4o-mini");
        }

        @Test
        void 含空白被拒() {
            assertThatThrownBy(() -> ModelName.of("gpt 4")).isInstanceOf(NexoraException.class);
        }

        @Test
        void 超长被拒() {
            assertThatThrownBy(() -> ModelName.of("m".repeat(ModelName.MAX_LENGTH + 1)))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("2202 ⚠️ ApiKey.toString 不含明文")
    class ApiKeyTest {

        @Test
        @DisplayName("⚠️ toString 打码 —— 防 log.info(\"{}\", key) 泄露")
        void toString打码() {
            ApiKey key = ApiKey.of("sk-super-secret-value");
            assertThat(key.toString()).isEqualTo("ApiKey(***)");
            assertThat(key.toString()).doesNotContain("sk-");
            assertThat(key.toString()).doesNotContain("secret");
        }

        @Test
        void 太短被拒() {
            assertThatThrownBy(() -> ApiKey.of("short")).isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("摘要")
    class PromptDigestTest {

        @Test
        void 相同文本同摘要() {
            assertThat(PromptDigest.of("abc").value()).isEqualTo(PromptDigest.of("abc").value());
        }

        @Test
        void 摘要形状是64位小写hex() {
            assertThat(PromptDigest.of("abc").value()).matches("^[0-9a-f]{64}$");
        }

        @Test
        void 非法摘要被拒() {
            assertThatThrownBy(() -> new PromptDigest("ABC")).isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("2215 TokenUsage 的 estimated 标记")
    class TokenUsageTest {

        @Test
        void 精确用量不带估算标记() {
            assertThat(TokenUsage.exact(10, 20).estimated()).isFalse();
        }

        @Test
        void 估算用量带标记() {
            assertThat(TokenUsage.estimated(10, 20).estimated()).isTrue();
        }

        @Test
        @DisplayName("⚠️ 近似值按 4 字符 ≈ 1 token，且必须标 estimated")
        void 近似值标记为估算() {
            TokenUsage usage = TokenUsage.approximate(400, 80);
            assertThat(usage.promptTokens()).isEqualTo(100);
            assertThat(usage.completionTokens()).isEqualTo(20);
            assertThat(usage.estimated()).as("估算值不能冒充实测值").isTrue();
        }

        @Test
        void 负数被拒() {
            assertThatThrownBy(() -> TokenUsage.exact(-1, 0))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("不能为负");
        }
    }

    @Nested
    @DisplayName("⚠️ 2210 InvocationStatus 没有状态机（形状保证）")
    class InvocationStatusShapeTest {

        @Test
        @DisplayName("两个值都是终态，且**不存在** requireTransitionTo 方法")
        void 没有转移方法() {
            assertThat(InvocationStatus.values())
                    .as("只有成功/失败 —— 没有 PENDING（记录一次写定）")
                    .containsExactly(InvocationStatus.SUCCEEDED, InvocationStatus.FAILED);
            assertThatThrownBy(() ->
                            InvocationStatus.class.getMethod("requireTransitionTo", InvocationStatus.class))
                    .as("给它配一套转移表只会让人以为「有地方会改它」")
                    .isInstanceOf(NoSuchMethodException.class);
        }
    }

    @Nested
    @DisplayName("2211 ProposalStatus 状态机")
    class ProposalStatusTest {

        @Test
        void 允许的转移() {
            assertThat(ProposalStatus.PROPOSED.allowedTargets())
                    .containsExactlyInAnyOrder(
                            ProposalStatus.EXECUTED, ProposalStatus.REJECTED, ProposalStatus.FAILED);
        }

        @Test
        @DisplayName("⚠️ 三个终态都不能再转（含自转换）")
        void 终态不能再转() {
            for (ProposalStatus terminal : new ProposalStatus[] {
                    ProposalStatus.EXECUTED, ProposalStatus.REJECTED, ProposalStatus.FAILED}) {
                assertThat(terminal.isTerminal()).isTrue();
                assertThatThrownBy(() -> terminal.requireTransitionTo(ProposalStatus.EXECUTED))
                        .as("%s 是终态", terminal)
                        .isInstanceOf(NexoraException.class);
            }
        }

        @Test
        @DisplayName("⚠️ 自转换必须被拒（MEMORY.md 5.10：自转换最易漏）")
        void 自转换被拒() {
            assertThatThrownBy(() -> ProposalStatus.PROPOSED.requireTransitionTo(
                            ProposalStatus.PROPOSED))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("不允许");
        }
    }
}
