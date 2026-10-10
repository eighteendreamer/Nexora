package com.nexora.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 4 个配置聚合的单元测试（{@code 09-test-plan.md} §3.3 与 §七 不变式）。
 *
 * <p>⚠️ 它们与两个核心聚合的区别：<strong>可编辑、有版本、停用而不删除</strong>
 * （{@code 04} §六：删掉会让历史行的引用悬空）。
 */
class NotificationConfigAggregatesTest {

    private static final long TENANT = 9920001L;
    private static final long USER = 100L;
    private static final Instant NOW = Instant.parse("2026-10-09T05:00:00Z");
    private static final TemplateCode CODE = new TemplateCode("task.assigned");
    private static final EventCode EVENT = new EventCode("task.assigned");

    @Nested
    @DisplayName("NotificationTemplate")
    class TemplateTest {

        /**
         * 造一个模板。
         *
         * @return 模板
         */
        private static NotificationTemplate template() {
            return new NotificationTemplate(TENANT, CODE, "任务已分配", "「${taskName}」已分配给你", "u1", NOW);
        }

        @Test
        @DisplayName("新建：默认启用，版本 0")
        void 新建() {
            NotificationTemplate t = template();

            assertThat(t.enabled()).isTrue();
            assertThat(t.version()).isZero();
            assertThat(t.code()).isEqualTo(CODE);
        }

        @Test
        @DisplayName("⚠️ 模板正文<u>可以</u>含占位符（检查的是渲染之后）")
        void 模板可含占位符() {
            assertThat(template().body()).contains("${taskName}");
        }

        @Test
        @DisplayName("⚠️ 模板正文上限 8000，比渲染后的 4000 大（两条不同的规则）")
        void 模板正文上限更大() {
            assertThat(NotificationTemplate.BODY_MAX_LENGTH)
                    .isGreaterThan(Notification.BODY_MAX_LENGTH);
        }

        @Test
        @DisplayName("⚠️ 超过 8000 被拒")
        void 正文超长被拒() {
            String tooLong = "x".repeat(NotificationTemplate.BODY_MAX_LENGTH + 1);
            assertThatThrownBy(() -> new NotificationTemplate(TENANT, CODE, "t", tooLong, "u1", NOW))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 停用/启用幂等（重复调用返回 false）")
        void 停用启用幂等() {
            NotificationTemplate t = template();

            assertThat(t.disable("u2", NOW)).isTrue();
            assertThat(t.disable("u2", NOW)).isFalse();
            assertThat(t.enable("u2", NOW)).isTrue();
            assertThat(t.enable("u2", NOW)).isFalse();
        }

        @Test
        @DisplayName("⚠️ requireEnabled 对停用的模板抛 409")
        void 停用后不可发送() {
            NotificationTemplate t = template();
            t.disable("u2", NOW);

            assertThatThrownBy(t::requireEnabled).isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ update 只改标题与正文 —— **没有改模板码的方法**（它是被引用的一端）")
        void 不能改码() {
            NotificationTemplate t = template();
            t.update("新标题", "新正文", "u2", NOW);

            assertThat(t.title()).isEqualTo("新标题");
            assertThat(t.code()).as("模板码不可变").isEqualTo(CODE);
            assertThat(t.updatedBy()).isEqualTo("u2");
        }
    }

    @Nested
    @DisplayName("NotificationWorkflow")
    class WorkflowTest {

        /**
         * 造一个工作流。
         *
         * @param channels 渠道
         * @return 工作流
         */
        private static NotificationWorkflow workflow(List<NotificationChannel> channels) {
            return new NotificationWorkflow(TENANT, EVENT, CODE, channels, "u1", NOW);
        }

        @Test
        @DisplayName("新建：默认启用，渠道原样保留")
        void 新建() {
            NotificationWorkflow w =
                    workflow(List.of(NotificationChannel.IN_APP, NotificationChannel.EMAIL));

            assertThat(w.enabled()).isTrue();
            assertThat(w.channels())
                    .containsExactly(NotificationChannel.IN_APP, NotificationChannel.EMAIL);
            assertThat(w.eventCode()).isEqualTo(EVENT);
        }

        @Test
        @DisplayName("⚠️⚠️ 渠道列表为空被拒（至少要有一个渠道）")
        void 渠道不可为空() {
            assertThatThrownBy(() -> workflow(List.of())).isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️⚠️ 渠道列表有重复被拒 —— 重复会让同一条通知发两次（库层 CHECK 管不了重复）")
        void 渠道不可重复() {
            assertThatThrownBy(
                            () ->
                                    workflow(
                                            List.of(
                                                    NotificationChannel.EMAIL, NotificationChannel.EMAIL)))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("重复");
        }

        @Test
        @DisplayName("⚠️ 渠道列表不可含 null")
        void 渠道不可含空值() {
            assertThatThrownBy(() -> workflow(java.util.Arrays.asList(NotificationChannel.EMAIL, null)))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 渠道列表是**防御性不可变**的（改入参不影响聚合）")
        void 渠道防御性不可变() {
            java.util.List<NotificationChannel> mutable =
                    new java.util.ArrayList<>(List.of(NotificationChannel.EMAIL));
            NotificationWorkflow w = workflow(mutable);

            mutable.add(NotificationChannel.SMS);

            assertThat(w.channels()).containsExactly(NotificationChannel.EMAIL);
            assertThatThrownBy(() -> w.channels().add(NotificationChannel.SMS))
                    .isInstanceOf(UnsupportedOperationException.class);
        }

        @Test
        @DisplayName("⚠️ update 是**整体替换**（模板与渠道一起换）")
        void update整体替换() {
            NotificationWorkflow w = workflow(List.of(NotificationChannel.EMAIL));
            TemplateCode other = new TemplateCode("task.completed");

            w.update(other, List.of(NotificationChannel.IN_APP), "u2", NOW);

            assertThat(w.templateCode()).isEqualTo(other);
            assertThat(w.channels()).containsExactly(NotificationChannel.IN_APP);
        }

        @Test
        @DisplayName("⚠️ update 同样拒绝空清单与重复")
        void update也校验() {
            NotificationWorkflow w = workflow(List.of(NotificationChannel.EMAIL));

            assertThatThrownBy(() -> w.update(CODE, List.of(), "u2", NOW))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(
                            () ->
                                    w.update(
                                            CODE,
                                            List.of(NotificationChannel.EMAIL, NotificationChannel.EMAIL),
                                            "u2",
                                            NOW))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 停用后 requireEnabled 抛 409")
        void 停用后不可发送() {
            NotificationWorkflow w = workflow(List.of(NotificationChannel.EMAIL));
            w.disable("u2", NOW);

            assertThatThrownBy(w::requireEnabled).isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("NotificationProvider")
    class ProviderTest {

        /**
         * 造一个 Provider。
         *
         * @param channel 渠道
         * @return Provider
         */
        private static NotificationProvider provider(NotificationChannel channel) {
            return new NotificationProvider(
                    TENANT, channel, "smtp-1",
                    new ProviderConfig(Map.of("host", "smtp.example.com"), "notification/smtp/main"),
                    "u1", NOW);
        }

        @Test
        @DisplayName("新建：默认启用，配置原样保留")
        void 新建() {
            NotificationProvider p = provider(NotificationChannel.EMAIL);

            assertThat(p.enabled()).isTrue();
            assertThat(p.code()).isEqualTo("smtp-1");
            assertThat(p.config().credentialRef()).isEqualTo("notification/smtp/main");
        }

        @Test
        @DisplayName("⚠️⚠️ WEBHOOK 渠道**必须**配目标 URL（否则是一条注定失败的死配置）")
        void webhook必须有目标() {
            assertThatThrownBy(
                            () ->
                                    new NotificationProvider(
                                            TENANT, NotificationChannel.WEBHOOK, "hook-1",
                                            ProviderConfig.empty(), "u1", NOW))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining(NotificationProvider.WEBHOOK_URL_KEY);

            assertThatThrownBy(
                            () ->
                                    new NotificationProvider(
                                            TENANT, NotificationChannel.WEBHOOK, "hook-1",
                                            new ProviderConfig(Map.of("url", "   "), null), "u1", NOW))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️⚠️ WEBHOOK 的目标走 WebhookUrl 的第 1 道闸（非 https / 带凭据一律拒）")
        void webhook目标过第1道闸() {
            assertThatThrownBy(
                            () ->
                                    new NotificationProvider(
                                            TENANT, NotificationChannel.WEBHOOK, "hook-1",
                                            new ProviderConfig(Map.of("url", "http://hooks.example.com/x"), null),
                                            "u1", NOW))
                    .isInstanceOf(NexoraException.class);

            assertThatThrownBy(
                            () ->
                                    new NotificationProvider(
                                            TENANT, NotificationChannel.WEBHOOK, "hook-1",
                                            new ProviderConfig(
                                                    Map.of("url", "https://u:p@hooks.example.com/x"), null),
                                            "u1", NOW))
                    .as("带用户名密码的 URL 会进日志与审计")
                    .isInstanceOf(NexoraException.class);

            // 合法的 https 通过
            NotificationProvider ok =
                    new NotificationProvider(
                            TENANT, NotificationChannel.WEBHOOK, "hook-1",
                            new ProviderConfig(Map.of("url", "https://hooks.example.com/x"), null),
                            "u1", NOW);
            assertThat(ok.channel()).isEqualTo(NotificationChannel.WEBHOOK);
        }

        @Test
        @DisplayName("⚠️ update 也要过同一道闸（不能只在新建时校验）")
        void update也校验webhook目标() {
            NotificationProvider p =
                    new NotificationProvider(
                            TENANT, NotificationChannel.WEBHOOK, "hook-1",
                            new ProviderConfig(Map.of("url", "https://hooks.example.com/x"), null),
                            "u1", NOW);

            assertThatThrownBy(() -> p.update(ProviderConfig.empty(), "u2", NOW))
                    .isInstanceOf(NexoraException.class);
            assertThat(p.config().settings())
                    .as("被拒的更新不该改到原配置")
                    .containsEntry("url", "https://hooks.example.com/x");
        }

        @Test
        @DisplayName("⚠️ 非 Webhook 渠道不受目标 URL 约束（email 的 settings 里有 url 也无妨）")
        void 别的渠道不受约束() {
            NotificationProvider p =
                    new NotificationProvider(
                            TENANT, NotificationChannel.EMAIL, "smtp-1",
                            new ProviderConfig(Map.of("host", "smtp.example.com", "url", "whatever"), null),
                            "u1", NOW);

            assertThat(p.channel()).isEqualTo(NotificationChannel.EMAIL);
        }

        @Test
        @DisplayName("⚠️ IN_APP 不该有 Provider（它不经过外部服务，配了就是死配置）")
        void 站内信不可配provider() {
            assertThatThrownBy(() -> provider(NotificationChannel.IN_APP))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("死配置");
        }

        @ParameterizedTest
        @DisplayName("⚠️ 编码为空 / 空白被拒")
        @ValueSource(strings = {"", "   "})
        void 编码不可为空(String code) {
            assertThatThrownBy(
                            () ->
                                    new NotificationProvider(
                                            TENANT, NotificationChannel.EMAIL, code,
                                            ProviderConfig.empty(), "u1", NOW))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 编码超过 64 被拒（与库层 varchar(64) 同源）")
        void 编码超长被拒() {
            assertThatThrownBy(
                            () ->
                                    new NotificationProvider(
                                            TENANT, NotificationChannel.EMAIL,
                                            "x".repeat(NotificationProvider.CODE_MAX_LENGTH + 1),
                                            ProviderConfig.empty(), "u1", NOW))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 停用 / 启用 / 改配置（「可用」的规则在仓储的 SQL 里，见集成测试）")
        void 停用启用与改配置() {
            // ⚠️ 规则（`enabled = true` **且** `credential_ref IS NOT NULL`）在**生产里只有一份实现**
            //    —— `NotificationProviderRepositoryImpl.findUsableByChannel` 的 SQL 条件。
            //    它的**两条反例**由 `NotificationPersistenceIntegrationTest.不可用的两条分支` 覆盖。
            //    ⚠️ 这里只测「三个领域方法各自做了什么」——**不重复表达那条规则**
            //    （同一规则两个实现会漂移，MEMORY.md 1.8）。
            NotificationProvider p = provider(NotificationChannel.EMAIL);
            assertThat(p.enabled()).isTrue();
            assertThat(p.config().hasCredentialRef()).isTrue();

            p.disable("u2", NOW);
            assertThat(p.enabled()).isFalse();
            p.enable("u2", NOW);
            assertThat(p.enabled()).isTrue();

            p.update(new ProviderConfig(Map.of("host", "h"), null), "u2", NOW);
            assertThat(p.config().hasCredentialRef()).isFalse();
        }

        @Test
        @DisplayName("⚠️ update 只改配置 —— **渠道与编码不可变**（它们是身份）")
        void 身份不可变() {
            NotificationProvider p = provider(NotificationChannel.EMAIL);

            p.update(ProviderConfig.empty(), "u2", NOW);

            assertThat(p.channel()).isEqualTo(NotificationChannel.EMAIL);
            assertThat(p.code()).isEqualTo("smtp-1");
            assertThat(p.updatedBy()).isEqualTo("u2");
        }

        @Test
        @DisplayName("⚠️ 停用/启用幂等")
        void 停用启用幂等() {
            NotificationProvider p = provider(NotificationChannel.EMAIL);

            assertThat(p.disable("u2", NOW)).isTrue();
            assertThat(p.disable("u2", NOW)).isFalse();
            assertThat(p.enable("u2", NOW)).isTrue();
            assertThat(p.enable("u2", NOW)).isFalse();
        }
    }

    @Nested
    @DisplayName("NotificationPreference")
    class PreferenceTest {

        private static final PreferenceCategory TASK = new PreferenceCategory("task");

        /**
         * 造一条偏好。
         *
         * @param enabled 是否接收
         * @return 偏好
         */
        private static NotificationPreference preference(boolean enabled) {
            return new NotificationPreference(
                    TENANT, USER, NotificationChannel.EMAIL, TASK, enabled, "u1", NOW);
        }

        @Test
        @DisplayName("新建：按（渠道 × 分类）定位")
        void 新建() {
            NotificationPreference p = preference(true);

            assertThat(p.userId()).isEqualTo(USER);
            assertThat(p.channel()).isEqualTo(NotificationChannel.EMAIL);
            assertThat(p.category()).isEqualTo(TASK);
        }

        @Test
        @DisplayName("⚠️ changeEnabled 幂等（同值返回 false，且不刷新 updatedBy）")
        void 变更幂等() {
            NotificationPreference p = preference(true);

            assertThat(p.changeEnabled(true, "u2", NOW)).isFalse();
            assertThat(p.updatedBy()).as("没变就不该记成 u2 改的").isEqualTo("u1");

            assertThat(p.changeEnabled(false, "u2", NOW)).isTrue();
            assertThat(p.enabled()).isFalse();
            assertThat(p.updatedBy()).isEqualTo("u2");
        }

        @Test
        @DisplayName("matches：只有渠道与分类**都**一致才命中")
        void 命中判定() {
            NotificationPreference p = preference(true);

            assertThat(p.matches(NotificationChannel.EMAIL, TASK)).isTrue();
            assertThat(p.matches(NotificationChannel.SMS, TASK)).isFalse();
            assertThat(p.matches(NotificationChannel.EMAIL, new PreferenceCategory("system"))).isFalse();
        }

        @Test
        @DisplayName("⚠️ 用户账号非正被拒（与库层 ck_..._user_positive 同源）")
        void 用户非正被拒() {
            assertThatThrownBy(
                            () ->
                                    new NotificationPreference(
                                            TENANT, 0L, NotificationChannel.EMAIL, TASK, true, "u1", NOW))
                    .isInstanceOf(NexoraException.class);
        }
    }
}
