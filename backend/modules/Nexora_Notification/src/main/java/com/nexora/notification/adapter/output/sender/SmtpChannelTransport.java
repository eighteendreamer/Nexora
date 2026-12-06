package com.nexora.notification.adapter.output.sender;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.secret.SecretCipher;
import com.nexora.core.security.secret.SecretCipherException;
import com.nexora.notification.domain.model.DeliveryOutcome;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.ProviderConfig;
import com.nexora.notification.domain.model.ProviderSecret;
import com.nexora.notification.domain.port.DeliveryResult;
import com.nexora.notification.domain.port.RenderedMessage;
import java.util.Properties;
import org.springframework.beans.factory.ObjectProvider;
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
 * <h2>⚠️⚠️ 凭据：<u>密文进、明文只在这一次连接里</u>（2026-10-31，O-49）</h2>
 * <p>原实现是「见到 {@code credentialRef} 就拒绝投递」—— 因为当时平台
 * <strong>没有</strong>「按名字取密钥」的存储（{@code Nexora_Core} 只有
 * {@code SecretCipher} 加解密器，不是密钥库）。后果是
 * <strong>真实渠道的投递从交付起就发不出去</strong>，而界面上一切正常。
 *
 * <p>现在凭据以 <strong>密文</strong> 存在 {@code notification_provider.encrypted_secret}
 * （与 M10 的 {@code server_credential} 同一约定），本实现在这里解一次、
 * 交给 {@code JavaMailSenderImpl} 的 AUTH。
 *
 * <p>三条 fail-closed 分支，<strong>都不重试</strong>（重试也解不开）：
 * <ul>
 *   <li>主密钥未配置 → {@code unavailable}（运维问题）；</li>
 *   <li>密文损坏 / 主密钥已轮换 → {@code unavailable}，<strong>绝不</strong>降级成匿名裸连；</li>
 *   <li>没配凭据 → 照常发（匿名中继是合法配置，只是多数公网中继会拒）。</li>
 * </ul>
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

    /** 可选的 AUTH 用户名；缺省取发件人地址。 */
    static final String USERNAME_KEY = "username";

    /** 加解密器（M10 声明的唯一 bean；用 {@code ObjectProvider} 以免强依赖）。 */
    private final ObjectProvider<SecretCipher> cipherProvider;

    /**
     * 构造。
     *
     * @param cipherProvider 加解密器（可选依赖 —— 没有主密钥时投递 fail-closed）
     */
    SmtpChannelTransport(ObjectProvider<SecretCipher> cipherProvider) {
        this.cipherProvider = cipherProvider;
    }

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.EMAIL;
    }

    @Override
    public DeliveryResult send(
            RenderedMessage message, ProviderConfig config, ProviderSecret secret) {
        String host = trimToNull(config.settings().get(HOST_KEY));
        String from = trimToNull(config.settings().get(FROM_KEY));
        if (host == null || from == null) {
            return DeliveryResult.failed(
                    DeliveryOutcome.of(
                            CODE_NOT_CONFIGURED,
                            "SMTP Provider 必须在 config 里配 " + HOST_KEY + " 与 " + FROM_KEY));
        }

        int port = parsePort(config.settings().get(PORT_KEY));
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(host);
        sender.setPort(port);
        sender.setDefaultEncoding("UTF-8");
        Properties properties = mailProperties(port, config.settings(), secret.configured());
        sender.setJavaMailProperties(properties);

        // ⚠️⚠️ 有凭据就必须认证；解不开就**不发**（见下面的三个分支）
        if (secret.configured()) {
            String password;
            try {
                password = requireCipher().decrypt(secret.ciphertext());
            } catch (SecretCipherException broken) {
                // ⚠️ 必须先捕子类：`SecretCipherException extends NexoraException`，
                //    顺序反了会编译不过（「已捕获异常类型」），而**改对顺序**才是本意 ——
                //    密文损坏 / 主密钥已轮换，重试无用，且**绝不能**降级成匿名裸连：
                //    那样投递会「成功」，而实际上没有认证（与 fail-closed 的初衷相反）
                return DeliveryResult.unavailable(
                        "Provider 凭据无法解密（主密钥可能已轮换，请重新录入口令）");
            } catch (NexoraException unavailable) {
                // 主密钥没配 —— 运维问题，重试无用
                return DeliveryResult.unavailable(unavailable.getMessage());
            }
            // ⚠️ 用户名默认取发件人地址：SMTP AUTH 的用户名几乎总是邮箱本身，
            //    而把它做成必填配置会让「只配 host/from/口令」这一常见情形莫名失败。
            String username = trimToNull(config.settings().get(USERNAME_KEY));
            sender.setUsername(username == null ? from : username);
            sender.setPassword(password);
        }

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
     * 取加解密器（<strong>M10 声明的那个唯一 bean</strong>）。
     *
     * <p>⚠️ 本模块<strong>不</strong>自己声明 {@code SecretCipher} bean：全仓只有
     * {@code serverModuleConfiguration} 一处声明它，再声明一个会让所有按类型注入的地方
     * 变成二义（M22 的 {@code AiSecretAdapter} 记过同一件事）。
     *
     * @return 加解密器
     * @throws NexoraException 主密钥未配置（fail-closed，不降级成明文 / 裸连）
     */
    private SecretCipher requireCipher() {
        SecretCipher cipher = cipherProvider.getIfAvailable();
        if (cipher == null) {
            throw new NexoraException(
                    ErrorCode.MODULE_DISABLED,
                    "Provider 已配置凭据，但平台主密钥未就绪（NEXORA_SECRET_MASTER_KEY）—— 拒绝裸连");
        }
        return cipher;
    }

    /**
     * 超时、认证与 TLS/SSL 属性。
     *
     * @param port       端口
     * @param settings   配置映射
     * @param hasSecret  是否配置了 SMTP 凭据
     * @return Jakarta Mail 的属性集
     */
    private static Properties mailProperties(
            int port, java.util.Map<String, String> settings, boolean hasSecret) {
        Properties properties = new Properties();
        properties.setProperty("mail.smtp.connectiontimeout", TIMEOUT_MS);
        properties.setProperty("mail.smtp.timeout", TIMEOUT_MS);
        properties.setProperty("mail.smtp.writetimeout", TIMEOUT_MS);
        if (hasSecret) {
            properties.setProperty("mail.smtp.auth", "true");
        }
        String starttls = trimToNull(settings.get("starttls"));
        String ssl = trimToNull(settings.get("ssl"));
        if ("true".equalsIgnoreCase(ssl) || (ssl == null && port == 465)) {
            properties.setProperty("mail.smtp.ssl.enable", "true");
        } else if ("true".equalsIgnoreCase(starttls) || (starttls == null && port == 587)) {
            properties.setProperty("mail.smtp.starttls.enable", "true");
        }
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
