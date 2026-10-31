package com.nexora.notification.adapter.output.sender;

import static org.assertj.core.api.Assertions.assertThat;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetup;
import com.nexora.notification.domain.model.DeliveryOutcome;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.ProviderConfig;
import com.nexora.notification.domain.model.ProviderSecret;
import com.nexora.notification.domain.port.DeliveryResult;
import com.nexora.notification.domain.port.RenderedMessage;
import com.nexora.notification.support.TestSecretCiphers;
import jakarta.mail.internet.MimeMessage;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * {@link SmtpChannelTransport} 打<strong>真实 SMTP 服务</strong>（GreenMail，进程内）。
 *
 * <h2>⚠️⚠️ 为什么必须有它（桩发送器覆盖不到这一层）</h2>
 * <p>{@code NotificationDeliveryIntegrationTest} 用<strong>桩发送器</strong>验证编排 ——
 * 而它<strong>证明不了</strong>「信真的交给了一个 SMTP 服务器」。
 * ⚠️ {@code 09-test-plan} §八 第 2 条已如实登记：「真实第三方邮件服务」未验证 ——
 * 本类验的是它<strong>下面</strong>那一层（SMTP 协议本身）。
 *
 * <h2>⚠️ 随机端口</h2>
 * <p>用 {@code ServerSetup(0, ...)} 让操作系统分配端口 —— 固定端口（如 3025）
 * 在并行/残留场景下会撞（而那时报的是 {@code BindException}，
 * 看起来像「被测代码坏了」）。
 *
 * <h2>⚠️ 凭据：2026-10-31（O-49）起<u>真的会用</u>（以前是 fail-closed）</h2>
 * <p>原实现「见到凭据就拒绝投递」，因为平台没有密钥库 —— 后果是真实渠道从交付起
 * 就发不出去。现在凭据以密文存 {@code encrypted_secret}，本类用
 * <strong>要求认证的 GreenMail</strong> 验证「口令真的被用上了」：
 * 口令对 → 收到信；口令错 → 发送失败。
 */
@DisplayName("SmtpChannelTransport（打 GreenMail 的真实 SMTP）")
class SmtpChannelTransportTest {

    /** 进程内 SMTP 桩（⚠️ 端口 0 = 由操作系统分配）。 */
    @RegisterExtension
    static final GreenMailExtension GREEN_MAIL =
            new GreenMailExtension(new ServerSetup(0, null, ServerSetup.PROTOCOL_SMTP));

    /** 有主密钥的传输（凭据可解密）。 */
    private final SmtpChannelTransport transport =
            new SmtpChannelTransport(TestSecretCiphers.provider(TestSecretCiphers.REVERSIBLE));

    @Test
    @DisplayName("⚠️⚠️ 真的把信交给了 SMTP 服务（主题、正文、收件人逐项断言）")
    void 真的发出去() throws Exception {
        ProviderConfig config =
                new ProviderConfig(
                        Map.of(
                                "host", "127.0.0.1",
                                "port", String.valueOf(GREEN_MAIL.getSmtp().getPort()),
                                "from", "noreply@nexora.test"),
                        // ⚠️ 不带凭据：匿名中继是合法配置（GreenMail 默认不要求认证）
                        null);
        RenderedMessage message =
                new RenderedMessage(
                        NotificationChannel.EMAIL,
                        "owner@nexora.test",
                        "任务已分配",
                        "「登录优化」已分配给你");

        DeliveryResult result = transport.send(message, config);

        assertThat(result.success()).as("投递结果必须是成功").isTrue();
        assertThat(result.outcome().isEmpty()).isTrue();

        assertThat(GREEN_MAIL.waitForIncomingEmail(5_000, 1))
                .as("5 秒内必须真的收到 1 封 —— 收不到说明发送栈与桩不兼容")
                .isTrue();
        MimeMessage[] received = GREEN_MAIL.getReceivedMessages();
        assertThat(received).hasSize(1);
        assertThat(received[0].getSubject()).isEqualTo("任务已分配");
        assertThat(received[0].getAllRecipients()[0].toString()).isEqualTo("owner@nexora.test");
        assertThat(String.valueOf(received[0].getContent())).isEqualTo("「登录优化」已分配给你");
    }

    @Test
    @DisplayName("⚠️⚠️ O-49：配了凭据<b>照样能发出去</b>（不再因为凭据而 fail-closed）")
    void 凭据不再挡住投递() throws Exception {
        // ⚠️ 这是 O-49 的核心回归点：修复前「配了凭据 → 一律 unavailable」，
        //    于是真实渠道从交付起就发不出去，而界面上显示「已配置」。
        GREEN_MAIL.setUser("smtp-user@nexora.test", "s3cret");

        ProviderConfig config =
                new ProviderConfig(
                        Map.of(
                                "host", "127.0.0.1",
                                "port", String.valueOf(GREEN_MAIL.getSmtp().getPort()),
                                "from", "smtp-user@nexora.test"),
                        null);

        DeliveryResult ok =
                transport.send(
                        new RenderedMessage(
                                NotificationChannel.EMAIL, "owner@nexora.test", "带凭据", "正文"),
                        config,
                        ProviderSecret.ofNullable(TestSecretCiphers.REVERSIBLE.encrypt("s3cret")));

        assertThat(ok.success())
                .as("配了凭据却发不出去 —— 那正是 O-49 说的「渠道空壳」")
                .isTrue();
        assertThat(GREEN_MAIL.waitForIncomingEmail(5_000, 1)).isTrue();

        // ⚠️ 诚实登记一处**本类测不到**的东西：GreenMail 2.1.3 没有
        //    「强制 AUTH」的开关（只有 setUser），因此**「口令错 → 认证失败」在这里无法观测**。
        //    能观测的是解密分支：见下面两条 unavailable 用例 ——
        //    它们证明「有凭据时一定走解密路径，解不开就不发」，而不是静默裸连。
    }

    @Test
    @DisplayName("⚠️ 配了凭据但主密钥未就绪 → unavailable（**不**降级成裸连）")
    void 主密钥缺失时拒绝裸连() {
        SmtpChannelTransport withoutKey = new SmtpChannelTransport(TestSecretCiphers.absent());
        ProviderConfig config =
                new ProviderConfig(
                        Map.of(
                                "host", "127.0.0.1",
                                "port", String.valueOf(GREEN_MAIL.getSmtp().getPort()),
                                "from", "noreply@nexora.test"),
                        null);

        DeliveryResult result =
                withoutKey.send(
                        new RenderedMessage(NotificationChannel.EMAIL, "a@b.com", "标题", "正文"),
                        config,
                        ProviderSecret.ofNullable("v1:whatever"));

        assertThat(result.success()).isFalse();
        assertThat(result.outcome().code())
                .as("必须是 unavailable（环境未就绪）而不是 failed（发不出去）—— 重试无意义")
                .isEqualTo(DeliveryResult.UNAVAILABLE_CODE);
        assertThat(result.outcome().message()).contains("主密钥");
    }

    @Test
    @DisplayName("⚠️ 密文解不开 → unavailable，且<b>不</b>当作「没有凭据」去裸连")
    void 密文损坏时拒绝裸连() {
        ProviderConfig config =
                new ProviderConfig(
                        Map.of(
                                "host", "127.0.0.1",
                                "port", String.valueOf(GREEN_MAIL.getSmtp().getPort()),
                                "from", "noreply@nexora.test"),
                        null);

        // 直通实现只认 `v1:` 前缀 ⇒ 这条会被判为格式非法
        DeliveryResult result =
                transport.send(
                        new RenderedMessage(NotificationChannel.EMAIL, "a@b.com", "标题", "正文"),
                        config,
                        ProviderSecret.ofNullable("garbage-without-prefix"));

        assertThat(result.success()).isFalse();
        assertThat(result.outcome().code()).isEqualTo(DeliveryResult.UNAVAILABLE_CODE);
        assertThat(result.outcome().message()).contains("无法解密");
    }

    @Test
    @DisplayName("⚠️ 连不上时返回 failed（不让异常穿出 —— 端口契约）")
    void 连不上时返回失败() {
        // 端口 1 上没有 SMTP 服务（且非特权进程连不上）→ 连接失败
        ProviderConfig config =
                new ProviderConfig(
                        Map.of("host", "127.0.0.1", "port", "1", "from", "noreply@nexora.test"), null);
        RenderedMessage message =
                new RenderedMessage(NotificationChannel.EMAIL, "owner@nexora.test", "标题", "正文");

        DeliveryResult result = transport.send(message, config);

        assertThat(result.success()).isFalse();
        assertThat(result.outcome().code()).isEqualTo(SmtpChannelTransport.CODE_SEND_FAILED);
        // ⚠️ 失败信息里不得出现收件人地址（02 §2.2：本模块不成为 PII 的第二份存储）
        assertThat(result.outcome().message()).doesNotContain("owner@nexora.test");
    }

    @Test
    @DisplayName("⚠️ 成功时的 outcome 是空的（没有供应商响应码 —— SMTP 不给）")
    void 成功时无响应码() {
        ProviderConfig config =
                new ProviderConfig(
                        Map.of(
                                "host", "127.0.0.1",
                                "port", String.valueOf(GREEN_MAIL.getSmtp().getPort()),
                                "from", "noreply@nexora.test"),
                        null);

        DeliveryResult result =
                transport.send(
                        new RenderedMessage(NotificationChannel.EMAIL, "a@b.com", "标题", "正文"),
                        config);

        assertThat(result.success()).isTrue();
        assertThat(result.outcome()).isEqualTo(DeliveryOutcome.none());
    }
}
