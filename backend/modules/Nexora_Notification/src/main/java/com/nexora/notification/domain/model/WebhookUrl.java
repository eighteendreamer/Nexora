package com.nexora.notification.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.NotificationErrorCode;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Objects;

/**
 * Webhook 出站地址（{@code 02-domain-model.md} §四 第 3 条）。
 *
 * <h2>⚠️⚠️ 它是本模块最重的安全面（{@code 00-scope} D6 / {@code 01} D105）</h2>
 * <p>Webhook 是<strong>服务端主动发起</strong>的连接 —— 攻击者只要能让它指向
 * {@code http://169.254.169.254/…}（云元数据端点）或 {@code http://127.0.0.1:8086/…}
 * （本应用自己），就能把「配置一个 Webhook」变成<strong>读内部服务</strong>。
 *
 * <p>四道闸里，本值对象负责<strong>第 1 道</strong>：
 *
 * <table border="1">
 *   <caption>四道闸的分工</caption>
 *   <tr><th>#</th><th>闸</th><th>在哪一层</th></tr>
 *   <tr><td>1</td><td><strong>形状</strong>：必须 {@code https}、不含用户名密码、≤ 512</td>
 *       <td>✅ <strong>本值对象</strong></td></tr>
 *   <tr><td>2</td><td><strong>解析后校验 IP</strong>：私网 / 回环 / 链路本地一律拒</td>
 *       <td>⚠️ <strong>不在本类</strong> —— 它需要 DNS 解析（I/O）</td></tr>
 *   <tr><td>3</td><td>超时 + 响应体上限</td><td>发送适配器</td></tr>
 *   <tr><td>4</td><td>不跟随重定向</td><td>发送适配器</td></tr>
 * </table>
 *
 * <h2>⚠️ 为什么第 2 道闸<u>不能</u>放进本值对象</h2>
 * <p>值对象是<strong>纯函数</strong>（{@code 02} §五：领域服务与值对象<strong>都不做 I/O</strong>）——
 * 而「解析后校验 IP」需要一次 DNS 查询。把它塞进构造器会让
 * 「构造一个值对象」变成一次网络调用，而构造器在反序列化、比较、测试里都会被调用。
 *
 * <blockquote>
 * ⚠️ <strong>判据：值对象只做「看字符串就能判断」的校验；需要外部信息的一律下沉到适配器。</strong>
 * </blockquote>
 *
 * <h2>⚠️ 为什么强制 {@code https}</h2>
 * <p>{@code http} 会让投递内容（可能含业务信息）在链路上明文可见；
 * 而且 {@code http} 目标通常在内网 —— 它同时是 SSRF 的常见形态。
 *
 * @param value 地址（原样保存，不做规范化 —— 规范化会改变签名与目标语义）
 */
public record WebhookUrl(String value) {

    /** 最大长度。 */
    public static final int MAX_LENGTH = 512;

    /**
     * 构造并校验（第 1 道闸）。
     *
     * @param value 地址
     * @throws NexoraException 为空、超长、不是 https、带用户名密码、或无主机
     */
    public WebhookUrl {
        Objects.requireNonNull(value, "Webhook 地址不可为空");
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            throw invalid("Webhook 地址不可为空白");
        }
        if (trimmed.length() > MAX_LENGTH) {
            throw invalid("Webhook 地址不能超过 " + MAX_LENGTH + " 个字符，实际：" + trimmed.length());
        }
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException ex) {
            // ⚠️ 不回显 ex 的消息（它可能含原始输入），只给一个稳定的提示
            throw invalid("Webhook 地址不是合法的 URI");
        }
        String scheme = uri.getScheme();
        if (scheme == null || !"https".equals(scheme.toLowerCase(Locale.ROOT))) {
            throw invalid("Webhook 地址必须以 https:// 开头，实际：" + (scheme == null ? "(无协议)" : scheme));
        }
        // ⚠️ `https://user:pass@host/` —— 凭据会进日志与审计，且是钓鱼常见形态
        if (uri.getUserInfo() != null) {
            throw invalid("Webhook 地址不得包含用户名或密码");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw invalid("Webhook 地址缺少主机名");
        }
    }

    /**
     * 从可空值构造。
     *
     * @param value 地址，可为 {@code null}
     * @return 值对象，或 {@code null}
     */
    public static WebhookUrl orNull(String value) {
        return value == null ? null : new WebhookUrl(value);
    }

    /**
     * 主机名（供日志与审计使用）。
     *
     * <p>⚠️ 审计里<strong>只记主机名</strong>，不记完整 URL ——
     * 查询串里可能带 token（{@code 09-test-plan} 用例 59）。
     *
     * @return 主机名
     */
    public String host() {
        return URI.create(value.trim()).getHost();
    }

    /**
     * 构造一个统一的非法地址异常。
     *
     * @param reason 原因（<strong>不含</strong>原始输入）
     * @return 异常
     */
    private static NexoraException invalid(String reason) {
        return new NexoraException(NotificationErrorCode.NOTIFICATION_WEBHOOK_URL_INVALID, reason);
    }
}
