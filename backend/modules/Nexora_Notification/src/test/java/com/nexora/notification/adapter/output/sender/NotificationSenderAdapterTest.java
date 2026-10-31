package com.nexora.notification.adapter.output.sender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.notification.domain.model.DeliveryOutcome;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.ProviderConfig;
import com.nexora.notification.domain.model.ProviderSecret;
import com.nexora.notification.support.TestSecretCiphers;
import com.nexora.notification.domain.port.DeliveryResult;
import com.nexora.notification.domain.port.NotificationSender;
import com.nexora.notification.domain.port.RenderedMessage;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * {@link NotificationSenderAdapter} —— D101「一个端口」的落点。
 *
 * <h2>⚠️ 本类测的是<u>路由</u>，不是各渠道的实现</h2>
 * <p>渠道实现各有自己的测试（{@link WebhookOutboundTest} 等）。
 * 这里只回答两件事：<strong>「选对了实现吗」</strong>与<strong>「重复声明会怎样」</strong>。
 */
@DisplayName("NotificationSenderAdapter（D101 一个端口）")
class NotificationSenderAdapterTest {

    @Nested
    @DisplayName("路由")
    class 路由 {

        @Test
        @DisplayName("⚠️ 每个渠道都路由到自己的实现")
        void 按渠道路由() {
            StubTransport webhook = new StubTransport(NotificationChannel.WEBHOOK);
            StubTransport email = new StubTransport(NotificationChannel.EMAIL);
            StubTransport sms = new StubTransport(NotificationChannel.SMS);
            NotificationSender sender =
                    new NotificationSenderAdapter(List.of(webhook, email, sms));

            send(sender, NotificationChannel.WEBHOOK, null);
            send(sender, NotificationChannel.EMAIL, "a@b.com");
            send(sender, NotificationChannel.SMS, "13800000000");

            assertThat(webhook.calls).isEqualTo(1);
            assertThat(email.calls).isEqualTo(1);
            assertThat(sms.calls).isEqualTo(1);
        }

        @Test
        @DisplayName("⚠️ 没有实现的渠道 → 「环境未就绪」，不是 NPE（那会被报成 500）")
        void 缺实现时是unavailable() {
            // 只注册 EMAIL —— WEBHOOK 没有实现
            NotificationSender sender =
                    new NotificationSenderAdapter(List.of(new StubTransport(NotificationChannel.EMAIL)));

            DeliveryResult result = send(sender, NotificationChannel.WEBHOOK, null);

            assertThat(result.success()).isFalse();
            assertThat(result.outcome().code()).isEqualTo(DeliveryResult.UNAVAILABLE_CODE);
        }

        private static DeliveryResult send(
                NotificationSender sender, NotificationChannel channel, String recipient) {
            RenderedMessage message = new RenderedMessage(channel, recipient, "标题", "正文");
            return sender.send(message, ProviderConfig.empty());
        }
    }

    @Nested
    @DisplayName("结构守卫")
    class 结构 {

        @Test
        @DisplayName("⚠️⚠️ 同一个渠道被实现两次 → 启动即失败（不是「后注册的赢」）")
        void 重复渠道启动失败() {
            // ⚠️ Spring 会注入**两条**同渠道的 bean，而「谁生效」取决于 bean 顺序 ——
            //    那是一个**不报错**的随机行为（与 MEMORY.md 2.21 ③ 同族）
            assertThatThrownBy(
                            () ->
                                    new NotificationSenderAdapter(
                                            List.of(
                                                    new StubTransport(NotificationChannel.EMAIL),
                                                    new StubTransport(NotificationChannel.EMAIL))))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("EMAIL");
        }

        @Test
        @DisplayName("⚠️⚠️ 生产装配恰好三个实现：EMAIL / SMS / WEBHOOK —— <u>没有</u> IN_APP")
        void 恰好三个实现() {
            // ⚠️ IN_APP 不经过端口（它读写本模块自己的库）——
            //    给它写一个实现意味着「站内信要经过外部服务」，那是错的
            assertThat(List.of(
                            new SmtpChannelTransport(TestSecretCiphers.provider(TestSecretCiphers.REVERSIBLE)),
                            new SmsChannelTransport(),
                            new WebhookChannelTransport(host -> List.of(), new WebhookHttpClient())))
                    .extracting(ChannelTransport::channel)
                    .containsExactlyInAnyOrder(
                            NotificationChannel.EMAIL,
                            NotificationChannel.SMS,
                            NotificationChannel.WEBHOOK)
                    .doesNotContain(NotificationChannel.IN_APP);
        }
    }

    @Nested
    @DisplayName("SMS 桩（00-scope D2：第一阶段只留端口）")
    class 短信桩 {

        @Test
        @DisplayName("⚠️ 返回「环境未就绪」而不是「发送失败」，也<u>不</u>静默成功")
        void 短信返回未就绪() {
            DeliveryResult result =
                    new SmsChannelTransport()
                            .send(
                                    new RenderedMessage(
                                            NotificationChannel.SMS, "13800000000", "标题", "正文"),
                                    ProviderConfig.empty());

            assertThat(result.success())
                    .as("⚠️ 静默成功会让用户以为短信已送达 —— 那是最坏的一种")
                    .isFalse();
            assertThat(result.outcome().code()).isEqualTo(DeliveryResult.UNAVAILABLE_CODE);
            assertThat(result.outcome().message()).contains("尚未接入");
        }
    }

    @Nested
    @DisplayName("SMTP：credentialRef 不再是 fail-closed 的开关（O-49）")
    class 邮件凭据语义 {

        @Test
        @DisplayName("⚠️⚠️ 只有 credentialRef（旧字段）→ <b>照常去连</b>，不再拒绝投递")
        void 只有旧键名时照常发送() {
            // ⚠️ 2026-10-31 之前这里断言的是「配了 credentialRef 就 unavailable」，
            //    因为平台没有密钥库、只能 fail-closed。而那条 fail-closed 让
            //    **真实渠道从交付起就发不出去**（而界面上一切正常）。
            //    现在凭据走 encrypted_secret，credentialRef 只留痕 —— 它**不该**再挡住投递。
            ProviderConfig withCredential =
                    new ProviderConfig(
                            Map.of("host", "127.0.0.1", "port", "1", "from", "noreply@x.com"),
                            "notification/smtp/main");

            DeliveryResult result =
                    new SmtpChannelTransport(TestSecretCiphers.provider(TestSecretCiphers.REVERSIBLE))
                            .send(
                                    new RenderedMessage(
                                            NotificationChannel.EMAIL, "a@b.com", "标题", "正文"),
                                    withCredential);

            assertThat(result.success()).isFalse();
            assertThat(result.outcome().code())
                    .as("必须是 failed（真的去连了但连不上），而不是 unavailable（被凭据挡住）——"
                            + "后者就是 O-49 那个「渠道空壳」")
                    .isEqualTo(SmtpChannelTransport.CODE_SEND_FAILED);
        }

        @Test
        @DisplayName("缺 host / from → 明确报「未配置」，不去连一个瞎猜的地址")
        void 缺配置时明确报错() {
            DeliveryResult result =
                    new SmtpChannelTransport(TestSecretCiphers.provider(TestSecretCiphers.REVERSIBLE))
                            .send(
                                    new RenderedMessage(
                                            NotificationChannel.EMAIL, "a@b.com", "标题", "正文"),
                                    ProviderConfig.empty());

            assertThat(result.success()).isFalse();
            assertThat(result.outcome().code())
                    .isEqualTo(SmtpChannelTransport.CODE_NOT_CONFIGURED);
        }
    }

    /** 记录调用次数的渠道桩。 */
    private static final class StubTransport implements ChannelTransport {

        private final NotificationChannel channel;
        private int calls;

        private StubTransport(NotificationChannel channel) {
            this.channel = channel;
        }

        @Override
        public NotificationChannel channel() {
            return channel;
        }

        @Override
        public DeliveryResult send(
                RenderedMessage message, ProviderConfig config, ProviderSecret secret) {
            calls++;
            return DeliveryResult.ok(DeliveryOutcome.none());
        }
    }
}
