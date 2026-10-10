package com.nexora.notification.adapter.output.sender;

import com.nexora.notification.domain.model.DeliveryOutcome;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.ProviderConfig;
import com.nexora.notification.domain.port.DeliveryResult;
import com.nexora.notification.domain.port.RenderedMessage;
import java.util.Properties;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

/**
 * Email 渠道的发送实现（{@code spring-boot-starter-mail} 的 {@code JavaMailSenderImpl}）。
 *
 * <h2>⚠️ 每次调用新建一个 {@code JavaMailSenderImpl}</h2>
 * <p>因为 host / port 是<strong>每个租户的 Provider 配置</strong>
 * （{@code AGENTS.md}：「只要配置会影响租户业务行为，就必须支持按租户维度生效」）——
 * 而平台的 {@code JavaMailSender} bean 是一个<strong>单例</strong>，无法按租户切换。
 *
 * <h2>⚠️⚠️ 凭据：<u>fail-closed</u>（如实登记的一处平台缺口）</h2>
 * <p>{@code ProviderConfig.credentialRef} 存的是「密钥管理里的<strong>键名</strong>」，
 * 而平台<strong>目前没有</strong>「按名字取密钥」的存储（{@code Nexora_Core} 只有
 * {@code SecretCipher} —— 一个加解密器，不是密钥库）。
 *
 * <p>因此本实现的选择是：<strong>配了 {@code credentialRef} 就拒绝投递</strong>
 * （返回 {@code unavailable}），而<strong>不是</strong>静默忽略它去连一个匿名中继。
 * ⚠️ 静默忽略会让「以为配了凭据、其实在裸连」这种问题<strong>看起来是成功的</strong>
 * （{@code MEMORY.md}：不报错但行为不对）。
 *
 * <p>⚠️ <strong>这条要等平台的密钥库落地后才能解除</strong> —— 已登记在
 * {@code 09-test-plan} §八 的「不做」清单里。
 *
 * <h2>⚠️ 它不做脱敏之外的任何日志</h2>
 * <p>收件人地址、正文<strong>都不进日志</strong>（{@code 02} §2.2）。
 */
@Component
class SmtpChannelTransport implements ChannelTransport {

    /** Provider 配置里的键。 */
    static final String HOST_KEY = "host";

    /** Provider 配置里的键。 */
    static final String PORT_KEY = "port";

    /** Provider 配置里的键：发件人地址（<strong>不是</strong>收件人）。 */
    static final String FROM_KEY = "from";

    /** 结果码：配置缺失。 */
    static final String CODE_NOT_CONFIGURED = "SMTP_NOT_CONFIGURED";

    /** 结果码：发送失败。 */
    static final String CODE_SEND_FAILED = "SMTP_SEND_FAILED";

    /** 连接 / 读写的超时（毫秒）—— ⚠️ 没有它会被慢 SMTP 拖死。 */
    private static final String TIMEOUT_MS = "5000";

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.EMAIL;
    }

    @Override
    public DeliveryResult send(RenderedMessage message, ProviderConfig config) {
        String host = trimToNull(config.settings().get(HOST_KEY));
        String from = trimToNull(config.settings().get(FROM_KEY));
        if (host == null || from == null) {
            return DeliveryResult.failed(
                    DeliveryOutcome.of(
                            CODE_NOT_CONFIGURED,
                            "SMTP Provider 必须在 config 里配 " + HOST_KEY + " 与 " + FROM_KEY));
        }
        if (config.hasCredentialRef()) {
            // ⚠️ fail-closed：见类注释（平台尚无「按名字取密钥」的存储）
            return DeliveryResult.unavailable(
                    "Provider 配了 credentialRef，但平台的密钥库尚未接入 —— 拒绝裸连");
        }

        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(host);
        sender.setPort(parsePort(config.settings().get(PORT_KEY)));
        sender.setDefaultEncoding("UTF-8");
        sender.setJavaMailProperties(timeouts());

        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(from);
        mail.setTo(message.recipient());
        mail.setSubject(message.title());
        mail.setText(message.body());

        try {
            sender.send(mail);
            return DeliveryResult.ok(DeliveryOutcome.none());
        } catch (MailException ex) {
            // ⚠️ 只记异常类名 —— SMTP 的错误消息里常带收件人地址与服务器细节
            return DeliveryResult.failed(
                    DeliveryOutcome.of(CODE_SEND_FAILED, "SMTP 发送失败：" + ex.getClass().getSimpleName()));
        }
    }

    /**
     * 超时属性。
     *
     * @return Jakarta Mail 的属性集
     */
    private static Properties timeouts() {
        Properties properties = new Properties();
        properties.setProperty("mail.smtp.connectiontimeout", TIMEOUT_MS);
        properties.setProperty("mail.smtp.timeout", TIMEOUT_MS);
        properties.setProperty("mail.smtp.writetimeout", TIMEOUT_MS);
        return properties;
    }

    /**
     * 解析端口（缺省 25）。
     *
     * @param raw 原始值
     * @return 端口
     */
    private static int parsePort(String raw) {
        String value = trimToNull(raw);
        if (value == null) {
            return 25;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            return 25;
        }
    }

    /**
     * 去空白；空白视为 {@code null}（让「配了个空的」与「没配」等价）。
     *
     * @param raw 原始值
     * @return 去空白后的值，或 {@code null}
     */
    private static String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
