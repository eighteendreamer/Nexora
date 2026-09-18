package com.nexora.audit.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 敏感值脱敏单元测试（{@code 09-test-plan.md} §2.1）。
 *
 * <p>本类是 M05 最核心的用例集，因为它同时有<strong>两个方向</strong>的错误，
 * 而两个方向都不会报错：
 * <ul>
 *   <li><strong>漏脱敏</strong>——敏感值静默进库，直到某次安全审计才发现；</li>
 *   <li><strong>过度脱敏</strong>——detail 被脱成一句 {@code ***}，
 *       记录仍在但信息量为零，事后取证只能靠 {@code action} 猜。</li>
 * </ul>
 * 因此「应被替换」与「不应被替换」两类断言必须同时存在。
 */
class SensitiveValueRedactorTest {

    private static final String MASK = SensitiveValueRedactor.MASK;

    @Nested
    @DisplayName("应被替换")
    class 应被替换 {

        @Test
        void 密码键值形态应被替换() {
            var result = SensitiveValueRedactor.redact("重置失败 password=Abc123!");

            assertThat(result.value()).isEqualTo("重置失败 password=" + MASK);
            assertThat(result.redacted()).isTrue();
        }

        @Test
        void 令牌键值形态应被替换() {
            assertThat(SensitiveValueRedactor.redact("token: abcdefghij").value())
                    .isEqualTo("token:" + MASK);
            assertThat(SensitiveValueRedactor.redact("apiKey=abcdefghij").value())
                    .isEqualTo("apiKey=" + MASK);
            assertThat(SensitiveValueRedactor.redact("secret=abcdefghij").value())
                    .isEqualTo("secret=" + MASK);
        }

        @Test
        void Bearer令牌应被替换且不残留令牌原文() {
            var result = SensitiveValueRedactor.redact("Authorization: Bearer abcdefgh12345678");

            assertThat(result.value()).doesNotContain("abcdefgh12345678");
            assertThat(result.redacted()).isTrue();
        }

        @Test
        void 裸Bearer令牌应被替换() {
            var result = SensitiveValueRedactor.redact("请求头携带 bearer abcdefgh12345678 已失效");

            assertThat(result.value()).doesNotContain("abcdefgh12345678");
            assertThat(result.redacted()).isTrue();
        }

        @Test
        void JWT应被替换() {
            String jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.c2lnbmF0dXJlLWtleQ";

            var result = SensitiveValueRedactor.redact("登录令牌 " + jwt);

            assertThat(result.value()).isEqualTo("登录令牌 " + MASK);
            assertThat(result.redacted()).isTrue();
        }

        @Test
        void 私钥块应被替换() {
            String key = "-----BEGIN PRIVATE KEY-----\nMIIEvQIBADANBg\n-----END PRIVATE KEY-----";

            assertThat(SensitiveValueRedactor.redact("密钥 " + key).value())
                    .isEqualTo("密钥 " + MASK);
        }

        @Test
        void 连接串内嵌凭据应被替换() {
            var result = SensitiveValueRedactor.redact("连接 postgresql://appuser:S3cret@db:5432/nexora");

            assertThat(result.value()).isEqualTo("连接 postgresql://***:***@db:5432/nexora");
            assertThat(result.redacted()).isTrue();
        }

        @Test
        void 云厂商Key应被替换() {
            assertThat(SensitiveValueRedactor.redact("AKIAIOSFODNN7EXAMPLE").value())
                    .isEqualTo(MASK);
        }

        @Test
        void 已掩码内容幂等() {
            String once = SensitiveValueRedactor.redact("password=Abc123!").value();
            String twice = SensitiveValueRedactor.redact(once).value();

            assertThat(twice).isEqualTo(once);
        }
    }

    @Nested
    @DisplayName("不应被替换（防过度脱敏）")
    class 不应被替换 {

        @Test
        void 裸关键词不应被替换() {
            assertThat(SensitiveValueRedactor.redact("重置了用户密码").value())
                    .isEqualTo("重置了用户密码");
            assertThat(SensitiveValueRedactor.redact("token 刷新失败").value())
                    .isEqualTo("token 刷新失败");
            assertThat(SensitiveValueRedactor.redact("secret 轮换完成").value())
                    .isEqualTo("secret 轮换完成");
        }

        @Test
        void vault引用不应被替换() {
            // §57：vault:// 是引用而不是明文，脱掉它会丢失「改的是哪个密钥」这一信息
            assertThat(SensitiveValueRedactor.redact("vault://smtp-password").value())
                    .isEqualTo("vault://smtp-password");
        }

        @Test
        void 未命中时redacted为false() {
            assertThat(SensitiveValueRedactor.redact("普通描述，无敏感值").redacted()).isFalse();
        }

        @Test
        void 空值不报错且不标记脱敏() {
            assertThat(SensitiveValueRedactor.redact(null).value()).isEmpty();
            assertThat(SensitiveValueRedactor.redact(null).redacted()).isFalse();
            assertThat(SensitiveValueRedactor.redact("").redacted()).isFalse();
        }
    }
}
