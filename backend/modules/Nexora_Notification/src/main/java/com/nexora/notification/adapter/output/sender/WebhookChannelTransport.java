package com.nexora.notification.adapter.output.sender;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.net.HostResolver;
import com.nexora.core.common.net.OutboundAddressPolicy;
import com.nexora.notification.domain.model.DeliveryOutcome;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationProvider;
import com.nexora.notification.domain.model.ProviderConfig;
import com.nexora.notification.domain.model.ProviderSecret;
import com.nexora.notification.domain.model.WebhookUrl;
import com.nexora.notification.domain.port.DeliveryResult;
import com.nexora.notification.domain.port.RenderedMessage;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Webhook 渠道的发送实现（{@code 01-module-design} D105 的四道闸）。
 *
 * <h2>四道闸的分工（⚠️ 逐条对应 {@code 09-test-plan} §3.4 的用例 45–60）</h2>
 * <table>
 *   <tr><th>#</th><th>闸</th><th>落点</th></tr>
 *   <tr><td>1</td><td>只允许 {@code https://}、无凭据、≤ 512</td>
 *       <td>领域层值对象 {@link WebhookUrl} 的构造器（<strong>本类只是调用它</strong>）</td></tr>
 *   <tr><td>2</td><td><strong>解析后校验 IP</strong></td>
 *       <td>本类（{@link HostResolver} + {@link OutboundAddressPolicy}）</td></tr>
 *   <tr><td>3</td><td>超时 + 响应体上限</td><td>{@link WebhookHttpClient}</td></tr>
 *   <tr><td>4</td><td>不跟随重定向</td><td>{@link WebhookHttpClient}（构造时 {@code Redirect.NEVER}）</td></tr>
 * </table>
 *
 * <h2>⚠️⚠️ 第 2 道闸为什么必须在适配器而不是领域层</h2>
 * <p>它要<strong>发 DNS 查询</strong>，而领域层不允许有 I/O（{@code 02} §五 的分层）。
 *
 * <h2>⚠️⚠️ 为什么校验的是「解析后的 IP」而不是主机名</h2>
 * <p>{@code evil.example.com} 可以解析到 {@code 127.0.0.1}（DNS rebinding 是同一族）。
 * ⚠️ 而且必须<strong>校验<u>全部</u>解析结果</strong> —— 只查第一条会让
 * 「第一条是公网、第二条是内网」这种 DNS 轮询配置漏过去。
 *
 * <h2>⚠️ 域名只解析一次</h2>
 * <p>用例 54：解析与校验必须发生在<strong>同一次结果</strong>上，
 * 否则会出现「<strong>校验 A、连 B</strong>」。
 * ⚠️ 本类<strong>把校验过的地址交给 HTTP 层之外的调用方</strong>是不可能的
 * （{@code HttpClient} 按 URI 自行解析），因此这里<strong>如实登记</strong>：
 * 本实现是「校验一次 + 立即发起请求」，把 rebinding 的窗口压到最小，
 * 但<strong>不是</strong>「绑定到已校验 IP 再连」那种强保证。
 */
@Component
class WebhookChannelTransport implements ChannelTransport {

    /** Provider 配置里目标地址的键（与 {@code NotificationProvider} 同源）。 */
    static final String URL_KEY = NotificationProvider.WEBHOOK_URL_KEY;

    /** 整体超时（{@code 01} D105 第 3 道闸）。 */
    static final Duration TIMEOUT = Duration.ofSeconds(5);

    /** 响应体读取上限（{@code 01} D105 第 3 道闸）。 */
    static final int MAX_BODY_BYTES = 4 * 1024;

    /** 结果码：目标地址形状非法（第 1 道闸）。 */
    static final String CODE_INVALID_TARGET = "INVALID_TARGET";

    /** 结果码：解析后落在禁止段（第 2 道闸）。 */
    static final String CODE_TARGET_BLOCKED = "TARGET_BLOCKED";

    /** 结果码：DNS 解析失败。 */
    static final String CODE_DNS_FAILED = "DNS_FAILED";

    private final HostResolver hostResolver;
    private final WebhookHttpClient httpClient;

    /**
     * 构造。
     *
     * @param hostResolver 域名解析（生产实现走系统 DNS；测试注入桩）
     * @param httpClient   HTTP 调用（第 3、4 道闸）
     */
    WebhookChannelTransport(HostResolver hostResolver, WebhookHttpClient httpClient) {
        this.hostResolver = hostResolver;
        this.httpClient = httpClient;
    }

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.WEBHOOK;
    }

    @Override
    public DeliveryResult send(
            RenderedMessage message, ProviderConfig config, ProviderSecret secret) {
        // ⚠️ Webhook 的凭据目前**不使用**：`04` §2.5 的 Webhook 只有目标 URL，
        //    没有「签名密钥」这个配置项。留着参数是为了让端口只有一个形状 ——
        //    将来加签名（HMAC）时改这一处，而不是改所有调用点。
        // ── 第 1 道闸：形状（复用领域层的值对象 —— 规则的唯一实现）──────────
        String raw = config.settings().get(URL_KEY);
        WebhookUrl target;
        try {
            target = new WebhookUrl(raw);
        } catch (NexoraException ex) {
            // ⚠️ 只记「形状非法」，**不回显 URL 本身** —— 它可能带凭据（用例 59）
            return DeliveryResult.failed(
                    DeliveryOutcome.of(CODE_INVALID_TARGET, "Webhook 目标地址非法"));
        }

        // ── 第 2 道闸：解析后校验 IP（⚠️ 校验**全部**结果）────────────────
        List<InetAddress> addresses;
        try {
            addresses = hostResolver.resolve(target.host());
        } catch (UnknownHostException ex) {
            return DeliveryResult.failed(
                    DeliveryOutcome.of(CODE_DNS_FAILED, "Webhook 域名解析失败"));
        }
        for (InetAddress address : addresses) {
            if (OutboundAddressPolicy.isBlocked(address)) {
                // ⚠️ 只记「被拒」，不记具体 IP —— 记了等于给攻击者一个探测内网的 oracle
                return DeliveryResult.failed(
                        DeliveryOutcome.of(CODE_TARGET_BLOCKED, "Webhook 目标解析到内网地址，已拒绝"));
            }
        }

        // ── 第 3、4 道闸：超时 / 响应体上限 / 不跟随重定向 ────────────────
        return httpClient.post(
                URI.create(target.value()), message.body(), TIMEOUT, MAX_BODY_BYTES);
    }
}
