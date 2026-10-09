package com.nexora.notification.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;

/**
 * 判定实验：<strong>进程内 SMTP 桩能否在本项目（Spring Boot 4 / JDK 21）跑通</strong>。
 *
 * <h2>⚠️⚠️ 为什么它必须在写业务代码之前跑</h2>
 * <p>{@code 00-scope} D2 定了「开发/测试用进程内 SMTP 桩，不拉容器」，
 * 而**「用哪个桩」不能靠推断** —— M19 的教训（{@code MEMORY.md} 2.9）：
 * {@code adobe/S3Mock} 是「最新稳定版」，却**面向 Spring Boot 3**，
 * 在本项目下 {@code NoClassDefFoundError: OrderedFormContentFilter}。
 * <strong>「它是最新稳定版」不等于「它能和我的框架共存」。</strong>
 *
 * <p>⚠️ 本机**没有 SMTP**（2026-10-09 实测：{@code bigdata-major} 内无 25/1025/465/587/8025，
 * 宿主这些端口全关），所以这一条**没有「本机现成服务」这条退路**
 * （M19 有 {@code rustfs}，本模块没有）。
 *
 * <h2>⚠️ 为什么用真实的 {@code JavaMailSender} 而不是直接调 GreenMail 的 API</h2>
 * <p>要验证的是「<strong>生产代码那条发送路径</strong>能否把信交给这个桩」——
 * 直接调桩自己的 API 只能证明「桩自己能用」，证明不了它和
 * {@code spring-boot-starter-mail} 能共存（<strong>而后者才是会出问题的地方</strong>）。
 */
@DisplayName("判定实验：进程内 SMTP 桩")
class SmtpStubProbeTest {

    /** 随机端口起一个真实的 SMTP 服务（进程内，不需要 Docker）。 */
    @RegisterExtension
    static final GreenMailExtension GREEN_MAIL = new GreenMailExtension(ServerSetupTest.SMTP);

    @Test
    @DisplayName("✅ 用 spring-boot-starter-mail 的 JavaMailSender 发一封信，桩能收到")
    void 能通过Spring的发送栈投递() throws Exception {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("127.0.0.1");
        sender.setPort(ServerSetupTest.SMTP.getPort());
        // ⚠️ 不设用户名/密码：GreenMail 默认不要求认证。
        //    真实部署走密钥管理（00-scope D1），凭据不进代码。

        MimeMessage message = sender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
        helper.setFrom("noreply@nexora.test");
        helper.setTo("owner@nexora.test");
        helper.setSubject("判定实验");
        helper.setText("这封信必须真的到达 —— 否则本模块的核心能力等于没做。");

        sender.send(message);

        // ⚠️ 等一小会儿：投递是异步的（SMTP 是请求-响应，但桩收信后写存储有一点延迟）
        assertThat(GREEN_MAIL.waitForIncomingEmail(5_000, 1))
                .as("5 秒内必须收到 1 封 —— 收不到说明桩与发送栈不兼容")
                .isTrue();

        MimeMessage[] received = GREEN_MAIL.getReceivedMessages();
        assertThat(received).hasSize(1);
        assertThat(received[0].getSubject()).isEqualTo("判定实验");
        assertThat(received[0].getAllRecipients()[0].toString()).isEqualTo("owner@nexora.test");
    }
}
