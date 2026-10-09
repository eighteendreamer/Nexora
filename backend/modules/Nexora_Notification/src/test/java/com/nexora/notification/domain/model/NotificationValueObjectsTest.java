package com.nexora.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 值对象的单元测试（{@code 09-test-plan.md} §3.4 与 §六 用例 164/165）。
 *
 * <p>每个值对象覆盖<strong>三个方向</strong>：<strong>合法</strong>、<strong>边界</strong>、
 * <strong>非法</strong> —— 只测合法值会让「校验根本没生效」的实现全绿。
 */
class NotificationValueObjectsTest {

    @Nested
    @DisplayName("TemplateCode（02 §四 第 2 条：至少两段，点分）")
    class TemplateCodeTest {

        @Test
        @DisplayName("合法：两段 / 三段 / 含连字符")
        void 合法() {
            assertThat(new TemplateCode("task.assigned").value()).isEqualTo("task.assigned");
            assertThat(new TemplateCode("system.maintenance.started").value())
                    .isEqualTo("system.maintenance.started");
            assertThat(new TemplateCode("ci-pipeline.failed").value()).isEqualTo("ci-pipeline.failed");
        }

        @ParameterizedTest
        @DisplayName("⚠️ 非法逐条被拒（单段 / 大写 / 下划线 / 斜杠 / 首段数字开头 / 空段）")
        @ValueSource(
                strings = {
                    // 只有一段（这是最要紧的一条：分类不是模板码）
                    "assigned",
                    // 大写
                    "Task.Assigned",
                    // 下划线
                    "task.assigned_to",
                    // 斜杠 —— 它还要做 URL 路径变量，含斜杠就做不了
                    "task/assigned",
                    // 首段数字开头
                    "1task.assigned",
                    // 空段
                    "task..assigned",
                    // 结尾点
                    "task.assigned.",
                    // 空白
                    "   ",
                })
        void 非法被拒(String value) {
            assertThatThrownBy(() -> new TemplateCode(value))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 超过 96 字符被拒（与库层 varchar(96) 同源）")
        void 超长被拒() {
            String tooLong = "a".repeat(95) + ".b";
            assertThat(tooLong.length()).isGreaterThan(TemplateCode.MAX_LENGTH);
            assertThatThrownBy(() -> new TemplateCode(tooLong)).isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 分类 = 首段，且它必然合法（复用同一个正则，不重写一遍）")
        void 分类是首段() {
            assertThat(new TemplateCode("task.assigned").category()).isEqualTo("task");
            assertThat(new TemplateCode("system.maintenance.started").category()).isEqualTo("system");
            // ⚠️ 分类的格式规则只有一份实现（TemplateCode.SEGMENT）—— 因此它必然能构造出值对象
            assertThat(new TemplateCode("task.assigned").preferenceCategory())
                    .isEqualTo(new PreferenceCategory("task"));
        }

        @Test
        @DisplayName("orNull：null 进 null 出")
        void orNull() {
            assertThat(TemplateCode.orNull(null)).isNull();
            assertThat(TemplateCode.orNull("task.assigned")).isNotNull();
        }
    }

    @Nested
    @DisplayName("EventCode（与 TemplateCode **同形状、不同概念**：共享 CodePatterns）")
    class EventCodeTest {

        @Test
        @DisplayName("合法：点分至少两段")
        void 合法() {
            assertThat(new EventCode("task.assigned").value()).isEqualTo("task.assigned");
            assertThat(new EventCode("requirement.status-changed").value())
                    .isEqualTo("requirement.status-changed");
        }

        @ParameterizedTest
        @DisplayName("⚠️ 与 TemplateCode 同一套非法形状（单段 / 大写 / 斜杠 / 空段）")
        @ValueSource(strings = {"assigned", "Task.Assigned", "task/assigned", "task..assigned", "   "})
        void 非法被拒(String value) {
            assertThatThrownBy(() -> new EventCode(value)).isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 与 TemplateCode 用同一条正则（形状只有一份实现，不各写一份）")
        void 与模板码同形状() {
            for (String candidate : List.of("task.assigned", "a.b.c", "ci-pipeline.failed", "x.y")) {
                assertThat(new EventCode(candidate).value())
                        .as("%s 在两者里都该合法", candidate)
                        .isEqualTo(new TemplateCode(candidate).value());
            }
        }

        @Test
        @DisplayName("⚠️ 超过 96 字符被拒（与库层 varchar(96) 同源）")
        void 超长被拒() {
            assertThatThrownBy(() -> new EventCode("a".repeat(95) + ".b"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("orNull：null 进 null 出")
        void orNull() {
            assertThat(EventCode.orNull(null)).isNull();
        }
    }

    @Nested
    @DisplayName("PreferenceCategory（单段；与 TemplateCode 共用正则）")
    class PreferenceCategoryTest {

        @Test
        @DisplayName("合法：单段小写")
        void 合法() {
            assertThat(new PreferenceCategory("task").value()).isEqualTo("task");
            assertThat(new PreferenceCategory("ci-pipeline").value()).isEqualTo("ci-pipeline");
        }

        @ParameterizedTest
        @DisplayName("⚠️ 非法：点分（那是模板码不是分类）/ 大写 / 空 / 首字符数字")
        @ValueSource(strings = {"task.assigned", "Task", "1task", "-task", "   "})
        void 非法被拒(String value) {
            assertThatThrownBy(() -> new PreferenceCategory(value)).isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 超过 32 字符被拒（与库层 varchar(32) 同源）")
        void 超长被拒() {
            assertThatThrownBy(() -> new PreferenceCategory("a".repeat(33)))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("WebhookUrl（02 §四 第 3 条：第 1 道闸 = 形状）")
    class WebhookUrlTest {

        @Test
        @DisplayName("合法：https + 主机 + 路径与查询串")
        void 合法() {
            assertThat(new WebhookUrl("https://hooks.example.com/notify?x=1").host())
                    .isEqualTo("hooks.example.com");
        }

        @ParameterizedTest
        @DisplayName("⚠️ 非 https 被拒（http / ftp / 无协议）—— http 同时是 SSRF 的常见形态")
        @ValueSource(strings = {"http://hooks.example.com/x", "ftp://h/x", "hooks.example.com/x"})
        void 非https被拒(String value) {
            assertThatThrownBy(() -> new WebhookUrl(value)).isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 带用户名密码被拒（凭据会进日志与审计，且是钓鱼常见形态）")
        void 带凭据被拒() {
            assertThatThrownBy(() -> new WebhookUrl("https://user:pass@hooks.example.com/x"))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("用户名或密码");
        }

        @Test
        @DisplayName("⚠️ 超过 512 字符被拒")
        void 超长被拒() {
            String tooLong = "https://hooks.example.com/" + "a".repeat(WebhookUrl.MAX_LENGTH);
            assertThatThrownBy(() -> new WebhookUrl(tooLong)).isInstanceOf(NexoraException.class);
        }

        @ParameterizedTest
        @DisplayName("⚠️ 缺主机 / 空白 / 非法 URI 被拒")
        @ValueSource(strings = {"https:///path", "   ", "https://"})
        void 形状非法被拒(String value) {
            assertThatThrownBy(() -> new WebhookUrl(value)).isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 地址里的非法字符不会被回显到错误消息里（避免日志注入）")
        void 错误消息不回显原始输入() {
            assertThatThrownBy(() -> new WebhookUrl("http://evil.example.com/\u0007bell"))
                    .isInstanceOf(NexoraException.class)
                    // 消息里只出现协议名，不出现完整输入
                    .hasMessageNotContaining("bell");
        }

        @Test
        @DisplayName("⚠️ host() 只给主机名 —— 审计里不记完整 URL（查询串可能带 token）")
        void host不含查询串() {
            assertThat(new WebhookUrl("https://h.example.com/p?token=abc").host())
                    .isEqualTo("h.example.com");
        }

        @Test
        @DisplayName("orNull：null 进 null 出")
        void orNull() {
            assertThat(WebhookUrl.orNull(null)).isNull();
        }
    }

    @Nested
    @DisplayName("ProviderConfig（02 §四 第 4 条：**不得有凭据**）")
    class ProviderConfigTest {

        @Test
        @DisplayName("合法：非敏感配置 + 凭据引用")
        void 合法() {
            ProviderConfig config =
                    new ProviderConfig(Map.of("host", "smtp.example.com", "port", "587"),
                            "notification/smtp/main");
            assertThat(config.settings()).containsEntry("host", "smtp.example.com");
            assertThat(config.credentialRef()).isEqualTo("notification/smtp/main");
            assertThat(config.hasCredentialRef()).isTrue();
        }

        @Test
        @DisplayName("合法：空配置 + 无凭据（IN_APP 这类渠道）")
        void 空配置() {
            assertThat(ProviderConfig.empty().settings()).isEmpty();
            assertThat(ProviderConfig.empty().hasCredentialRef()).isFalse();
        }

        @ParameterizedTest
        @DisplayName("⚠️ 配置里出现凭据键被拒（与库层 ck_..._config_no_secret 同源清单）")
        @ValueSource(strings = {"password", "secret", "apiKey", "api_key", "token", "PASSWORD", "ApiKey"})
        void 凭据键被拒(String key) {
            assertThatThrownBy(() -> new ProviderConfig(Map.of(key, "x"), null))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("凭据字段");
        }

        @Test
        @DisplayName("⚠️ credentialRef 为空白被拒（空串会让「没配」与「配了个空的」无法区分）")
        void 空白引用被拒() {
            assertThatThrownBy(() -> new ProviderConfig(Map.of(), "   "))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ credentialRef 超过 256 被拒（与库层 varchar(256) 同源）")
        void 超长引用被拒() {
            assertThatThrownBy(
                            () -> new ProviderConfig(Map.of(), "a".repeat(ProviderConfig.CREDENTIAL_REF_MAX_LENGTH + 1)))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 配置是防御性不可变的（改原 Map 不影响已构造的对象）")
        void 防御性不可变() {
            java.util.Map<String, String> mutable = new java.util.HashMap<>();
            mutable.put("host", "smtp.example.com");
            ProviderConfig config = new ProviderConfig(mutable, null);

            mutable.put("host", "evil.example.com");

            assertThat(config.settings()).containsEntry("host", "smtp.example.com");
            assertThatThrownBy(() -> config.settings().put("x", "y"))
                    .isInstanceOf(UnsupportedOperationException.class);
        }

        @Test
        @DisplayName("⚠️⚠️ 结构守卫：实例字段<u>恰好</u>两个分量，且没有任何字段名带凭据含义（用例 164）")
        void 结构上不含凭据字段() {
            // ⚠️ 这条测的是**结构**而不是行为：「未来有人加一个 apiKey 字段」
            //    不会被任何行为测试发现，而它会**不报错地**把凭据写进数据库。
            List<String> components =
                    Arrays.stream(ProviderConfig.class.getRecordComponents())
                            .map(RecordComponent::getName)
                            .toList();
            assertThat(components)
                    .as("ProviderConfig 的分量必须恰好是这两个")
                    .containsExactlyInAnyOrder("settings", "credentialRef");

            // ⚠️ **必须过滤静态字段** —— `getDeclaredFields()` 会把常量（FORBIDDEN_KEYS 等）
            //    也算进来，而它们不是 record 的分量。
            List<Field> instanceFields =
                    Arrays.stream(ProviderConfig.class.getDeclaredFields())
                            .filter(field -> !Modifier.isStatic(field.getModifiers()))
                            .toList();
            assertThat(instanceFields)
                    .as("实例字段必须恰好等于 record 的分量")
                    .hasSameSizeAs(components)
                    .allSatisfy(field -> assertThat(field.getName()).isIn("settings", "credentialRef"));

            // ⚠️ 但**所有**字段（含静态）都不得叫得像凭据 ——
            //    静态字段同样能藏一个硬编码的密钥。
            //    ⚠️ `credentialRef` 与 `CREDENTIAL_REF_*` **不算** ——
            //    它们是「凭据的引用」，正是本设计要求的形状。
            for (Field field : ProviderConfig.class.getDeclaredFields()) {
                String lower = field.getName().toLowerCase(Locale.ROOT);
                assertThat(lower)
                        .as("字段名 %s 不得含凭据含义", field.getName())
                        .doesNotContain("password")
                        .doesNotContain("secret")
                        .doesNotContain("token")
                        .doesNotContain("apikey")
                        .doesNotContain("api_key");
            }
        }

        @Test
        @DisplayName("⚠️ FORBIDDEN_KEYS 与库层 CHECK 的清单一致（两层缺一层有盲区）")
        void 禁止键清单() {
            assertThat(ProviderConfig.FORBIDDEN_KEYS)
                    .containsExactlyInAnyOrderElementsOf(
                            Set.of("password", "secret", "apikey", "api_key", "token"));
        }
    }

    @Nested
    @DisplayName("DeliveryOutcome（02 §四 第 5 条：脱敏是调用方的责任，这里只管长度）")
    class DeliveryOutcomeTest {

        @Test
        @DisplayName("合法：码 + 说明")
        void 合法() {
            DeliveryOutcome outcome = DeliveryOutcome.of("550", "mailbox unavailable");
            assertThat(outcome.code()).isEqualTo("550");
            assertThat(outcome.message()).isEqualTo("mailbox unavailable");
            assertThat(outcome.isEmpty()).isFalse();
        }

        @Test
        @DisplayName("⚠️ 超长**截断而不抛错** —— 诊断字段不该把观测问题升级成业务问题")
        void 超长截断() {
            String longMessage = "x".repeat(DeliveryOutcome.MESSAGE_MAX_LENGTH + 100);
            DeliveryOutcome outcome = DeliveryOutcome.of(null, longMessage);

            assertThat(outcome.message()).hasSize(DeliveryOutcome.MESSAGE_MAX_LENGTH);
        }

        @Test
        @DisplayName("⚠️ 空串与空白归一成 null（否则「有没有结果」会有两种表示）")
        void 空白归一() {
            assertThat(DeliveryOutcome.of("  ", "  ").isEmpty()).isTrue();
            assertThat(DeliveryOutcome.none().isEmpty()).isTrue();
        }

        @Test
        @DisplayName("⚠️ 去首尾空白")
        void 去空白() {
            assertThat(DeliveryOutcome.of(" 550 ", " oops ").code()).isEqualTo("550");
            assertThat(DeliveryOutcome.of(" 550 ", " oops ").message()).isEqualTo("oops");
        }
    }

    @Nested
    @DisplayName("NotificationChannel（02 §四 第 1 条：四个取值与 §30 逐条对应）")
    class NotificationChannelTest {

        @Test
        @DisplayName("parse：大小写与空白都被容忍")
        void parse容忍大小写() {
            assertThat(NotificationChannel.parse("email")).isEqualTo(NotificationChannel.EMAIL);
            assertThat(NotificationChannel.parse(" IN_APP ")).isEqualTo(NotificationChannel.IN_APP);
            assertThat(NotificationChannel.parse("Webhook")).isEqualTo(NotificationChannel.WEBHOOK);
        }

        @ParameterizedTest
        @DisplayName("⚠️ parse 非法：空 / 空白 / 不在四个之内")
        @ValueSource(strings = {"", "   ", "PUSH", "inapp"})
        void parse非法被拒(String raw) {
            assertThatThrownBy(() -> NotificationChannel.parse(raw))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ parse(null) 被拒（不是静默返回 null）")
        void parse空值被拒() {
            assertThatThrownBy(() -> NotificationChannel.parse(null))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 只有 IN_APP 不需要 Provider（它读写本模块自己的库）")
        void 只有站内信不需要provider() {
            assertThat(NotificationChannel.IN_APP.requiresProvider()).isFalse();
            assertThat(NotificationChannel.EMAIL.requiresProvider()).isTrue();
            assertThat(NotificationChannel.SMS.requiresProvider()).isTrue();
            assertThat(NotificationChannel.WEBHOOK.requiresProvider()).isTrue();
        }

        @Test
        @DisplayName("⚠️ 枚举名长度都在库层 varchar(16) 之内")
        void 枚举名不超列宽() {
            for (NotificationChannel channel : NotificationChannel.values()) {
                assertThat(channel.name().length()).isLessThanOrEqualTo(16);
            }
        }
    }
}
