package com.nexora.notification.adapter.output.sender;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.ProviderConfig;
import com.nexora.notification.domain.port.DeliveryResult;
import com.nexora.notification.domain.port.RenderedMessage;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Webhook 出站的<strong>四道闸</strong>（{@code 09-test-plan} §3.4 用例 45–60）。
 *
 * <h2>⚠️⚠️ 本类的测试策略：按「被测的那一层」选测法</h2>
 * <table>
 *   <tr><th>层</th><th>怎么测</th><th>为什么不混在一起</th></tr>
 *   <tr><td>IP 判定（纯函数）</td><td>{@link OutboundAddressPolicy} 直接调</td>
 *       <td>⚠️ 它<strong>不需要网络</strong>；用真实网络测它既慢又不稳，
 *           而且<strong>测不出「检查发生在哪一层」</strong>（{@code MEMORY.md} 2.7 ③）</td></tr>
 *   <tr><td>目标校验（第 1、2 道闸）</td><td>注入<strong>桩 resolver</strong>，给什么 IP 就判什么</td>
 *       <td>⚠️ 真实 DNS <strong>无法</strong>返回 {@code 169.254.169.254} 这类地址，
 *           也<strong>无法</strong>计数「解析了几次」</td></tr>
 *   <tr><td>HTTP 机制（第 3、4 道闸）</td><td>打<strong>本地</strong> {@code HttpServer}（JDK 自带）</td>
 *       <td>⚠️ 超时 / 不跟随重定向 / 响应体上限<strong>只能</strong>靠真实 HTTP 行为验证</td></tr>
 * </table>
 *
 * <h2>⚠️ 一个刻意的取舍：HTTP 机制测试<u>不</u>经过 IP 校验</h2>
 * <p>本地桩服务器必然在 {@code 127.0.0.1} 上，而回环<strong>正是</strong>第 2 道闸要拦的地址。
 * 若为了测试而给策略开一个「允许回环」的口子，那条口子就会成为<strong>生产里的绕过路径</strong>。
 * <p>因此本类<strong>把两层分开测</strong>：{@link WebhookHttpClient} 单独测（它<strong>本来就不做</strong> IP 校验），
 * 而 {@link WebhookChannelTransport} 用桩 resolver 测（永远走不到真实网络）。
 */
@DisplayName("Webhook 出站四道闸（09-test-plan §3.4 用例 45–60）")
class WebhookOutboundTest {

    // ═════════════════════════════════════════════════════════════
    // 地址策略（纯函数）—— 用例 48–53、60
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("第 2 道闸的核心判定（纯函数，不碰网络）")
    class 地址策略 {

        @Test
        @DisplayName("⚠️⚠️ 用例 48–51、60：内网 / 回环 / 链路本地 / IPv6 ULA / 保留段全部被拒")
        void 危险段全部被拒() throws Exception {
            for (String ip :
                    List.of(
                            // 私网（用例 48）
                            "10.1.2.3",
                            "172.16.0.1",
                            "192.168.1.1",
                            // 回环（用例 49）
                            "127.0.0.1",
                            "127.255.255.254",
                            // 链路本地 —— 云元数据端点（用例 50）
                            "169.254.169.254",
                            // IPv6 回环与 ULA（用例 51）
                            "::1",
                            "fc00::1",
                            "fd12:3456::1",
                            // 未指定 / 组播 / 广播 / 保留（用例 60）
                            "0.0.0.0",
                            "224.0.0.1",
                            "255.255.255.255",
                            "240.0.0.1",
                            // CGNAT 与保留段
                            "100.64.0.1",
                            "192.0.0.1",
                            "198.18.0.1")) {
                assertThat(OutboundAddressPolicy.isBlocked(InetAddress.getByName(ip)))
                        .as("%s 必须被拒", ip)
                        .isTrue();
            }
        }

        @Test
        @DisplayName("⚠️ 用例 52：公网地址必须<u>放行</u>（不能把合法地址也拦了）")
        void 公网放行() throws Exception {
            for (String ip : List.of("93.184.216.34", "8.8.8.8", "1.1.1.1", "2606:2800::1")) {
                assertThat(OutboundAddressPolicy.isBlocked(InetAddress.getByName(ip)))
                        .as("%s 不该被拒", ip)
                        .isFalse();
            }
        }

        @Test
        @DisplayName("⚠️⚠️ IPv4-mapped 是一条绕过路径：::ffff:127.0.0.1 必须被拒")
        void IPv4映射地址被拒() throws Exception {
            // ⚠️ 只判「是不是 IPv6」会放过它 —— 必须取出内嵌的 IPv4 再判
            for (String ip : List.of("::ffff:127.0.0.1", "::ffff:10.0.0.1", "::ffff:169.254.169.254")) {
                assertThat(OutboundAddressPolicy.isBlocked(InetAddress.getByName(ip)))
                        .as("%s 必须被拒", ip)
                        .isTrue();
            }
        }
    }

    // ═════════════════════════════════════════════════════════════
    // 第 1、2 道闸（经 transport，用桩 resolver）
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("第 1、2 道闸（经 WebhookChannelTransport，注入桩 resolver）")
    class 目标校验 {

        private CountingResolver resolver;
        private WebhookChannelTransport transport;

        @BeforeEach
        void 准备() {
            resolver = new CountingResolver(List.of());
            // ⚠️ 第 1、2 道闸失败时**不会**走到 HTTP，因此真实的 client 不会被使用
            transport = new WebhookChannelTransport(resolver, new WebhookHttpClient());
        }

        @Test
        @DisplayName("用例 45：http:// 被拒（第 1 道闸）")
        void http被拒() {
            DeliveryResult result = send("http://example.com/hook");

            assertThat(result.success()).isFalse();
            assertThat(result.outcome().code()).isEqualTo(WebhookChannelTransport.CODE_INVALID_TARGET);
            assertThat(resolver.calls).as("形状就非法，不该去解析 DNS").isZero();
        }

        @Test
        @DisplayName("用例 46：URL 带用户名密码被拒（第 1 道闸）")
        void 带凭据被拒() {
            assertThat(send("https://user:pass@example.com/hook").success()).isFalse();
            assertThat(send("https://user:pass@example.com/hook").outcome().code())
                    .isEqualTo(WebhookChannelTransport.CODE_INVALID_TARGET);
        }

        @Test
        @DisplayName("用例 47：URL 超长被拒（第 1 道闸）")
        void 超长被拒() {
            String tooLong = "https://example.com/" + "a".repeat(600);
            assertThat(send(tooLong).outcome().code())
                    .isEqualTo(WebhookChannelTransport.CODE_INVALID_TARGET);
        }

        @Test
        @DisplayName("⚠️⚠️ 用例 53：检查的是<u>解析后</u>的 IP —— evil.example.com → 127.0.0.1 被拒")
        void 解析后校验不是主机名() throws Exception {
            resolver = new CountingResolver(List.of(InetAddress.getByName("127.0.0.1")));
            transport = new WebhookChannelTransport(resolver, new WebhookHttpClient());

            // ⚠️ 域名本身完全合法（https、无凭据、不超长）—— 只有解析结果暴露了它
            DeliveryResult result = send("https://evil.example.com/hook");

            assertThat(result.success()).isFalse();
            assertThat(result.outcome().code()).isEqualTo(WebhookChannelTransport.CODE_TARGET_BLOCKED);
        }

        @Test
        @DisplayName("⚠️⚠️ 全部解析结果都要校验：第一条公网、第二条内网 → 仍被拒")
        void 全部结果都要校验() throws Exception {
            resolver =
                    new CountingResolver(
                            List.of(
                                    InetAddress.getByName("93.184.216.34"),
                                    InetAddress.getByName("10.0.0.5")));
            transport = new WebhookChannelTransport(resolver, new WebhookHttpClient());

            // ⚠️ 只查第一条会让 DNS 轮询配置漏过去
            assertThat(send("https://example.com/hook").outcome().code())
                    .isEqualTo(WebhookChannelTransport.CODE_TARGET_BLOCKED);
        }

        @Test
        @DisplayName("用例 54：域名只解析<u>一次</u>")
        void 只解析一次() throws Exception {
            resolver = new CountingResolver(List.of(InetAddress.getByName("10.0.0.1")));
            transport = new WebhookChannelTransport(resolver, new WebhookHttpClient());

            send("https://example.com/hook");

            // ⚠️ 解析两次会出现「校验 A、连 B」（第二次结果可能不同 —— DNS rebinding）
            assertThat(resolver.calls).isEqualTo(1);
        }

        @Test
        @DisplayName("⚠️ 用例 58：DNS 解析失败是「投递失败」而不是异常穿出")
        void 解析失败不抛异常() {
            resolver = new CountingResolver(List.of(), true);
            transport = new WebhookChannelTransport(resolver, new WebhookHttpClient());

            DeliveryResult result = send("https://no-such-host.example.com/hook");

            assertThat(result.success()).isFalse();
            assertThat(result.outcome().code()).isEqualTo(WebhookChannelTransport.CODE_DNS_FAILED);
        }

        @Test
        @DisplayName("⚠️ 用例 59：被拒时<u>不回显</u> URL 本身（它可能带凭据）")
        void 不回显URL() {
            String withCredentials = "https://user:s3cret@example.com/hook";

            DeliveryResult result = send(withCredentials);

            assertThat(result.outcome().message())
                    .as("结果说明里不得出现凭据")
                    .doesNotContain("s3cret")
                    .doesNotContain("user");
        }

        private DeliveryResult send(String url) {
            ProviderConfig config = new ProviderConfig(Map.of("url", url), null);
            RenderedMessage message =
                    new RenderedMessage(NotificationChannel.WEBHOOK, null, "标题", "{\"a\":1}");
            return transport.send(message, config);
        }
    }

    // ═════════════════════════════════════════════════════════════
    // 第 3、4 道闸（打本地桩服务器）
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("第 3、4 道闸（WebhookHttpClient，打本地桩 HTTP 服务）")
    class HTTP机制 {

        private final WebhookHttpClient client = new WebhookHttpClient();

        private HttpServer server;

        private int port;

        @BeforeEach
        void 起桩服务器() throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/ok", exchange -> respond(exchange, 200, "received"));
            server.createContext(
                    "/redirect",
                    exchange -> {
                        exchange.getResponseHeaders().add("Location", "/ok");
                        exchange.sendResponseHeaders(302, -1);
                        exchange.close();
                    });
            server.createContext(
                    "/huge",
                    exchange -> {
                        exchange.sendResponseHeaders(200, 0);
                        try (OutputStream out = exchange.getResponseBody()) {
                            out.write("x".repeat(200_000).getBytes(StandardCharsets.UTF_8));
                        }
                    });
            server.createContext(
                    "/slow",
                    exchange -> {
                        try {
                            Thread.sleep(3_000);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                        }
                        respond(exchange, 200, "late");
                    });
            server.createContext("/error", exchange -> respond(exchange, 500, "boom"));
            server.start();
            port = server.getAddress().getPort();
        }

        @AfterEach
        void 停桩服务器() {
            server.stop(0);
        }

        @Test
        @DisplayName("2xx → 成功")
        void 正常返回成功() {
            DeliveryResult result =
                    client.post(uri("/ok"), "{}", Duration.ofSeconds(3), 4 * 1024);

            assertThat(result.success()).isTrue();
            assertThat(result.outcome().code()).isEqualTo("200");
        }

        @Test
        @DisplayName("5xx → 失败（并记下状态码）")
        void 服务端错误失败() {
            DeliveryResult result =
                    client.post(uri("/error"), "{}", Duration.ofSeconds(3), 4 * 1024);

            assertThat(result.success()).isFalse();
            assertThat(result.outcome().code()).isEqualTo("500");
        }

        @Test
        @DisplayName("⚠️⚠️ 用例 55：<u>不跟随</u>重定向 —— 302 被当作失败，不是被跟到 /ok")
        void 不跟随重定向() {
            DeliveryResult result =
                    client.post(uri("/redirect"), "{}", Duration.ofSeconds(3), 4 * 1024);

            // ⚠️ 跟随重定向会绕过 IP 校验（302 的目标没被校验过）
            assertThat(result.success()).as("302 必须被当作失败").isFalse();
            assertThat(result.outcome().code()).isEqualTo("302");
        }

        @Test
        @DisplayName("⚠️ 用例 56：超时（且在超时内返回，不等满服务端的 3 秒）")
        void 超时() {
            long start = System.nanoTime();

            DeliveryResult result =
                    client.post(uri("/slow"), "{}", Duration.ofMillis(400), 4 * 1024);

            long elapsedMs = (System.nanoTime() - start) / 1_000_000;
            assertThat(result.success()).isFalse();
            assertThat(result.outcome().code()).isEqualTo("TIMEOUT");
            assertThat(elapsedMs).as("必须在超时内返回").isLessThan(3_000);
        }

        @Test
        @DisplayName("⚠️ 用例 57：响应体读满上限即停（不是读完全部再截断）")
        void 响应体上限() {
            int max = 1_024;

            DeliveryResult result = client.post(uri("/huge"), "{}", Duration.ofSeconds(5), max);

            // 服务端有 200_000 字节，而上限是 1024 —— 说明读满就停了
            assertThat(result.outcome().message().length())
                    .as("读取的片段不该超过上限（含状态码前缀的余量）")
                    .isLessThan(max + 64);
        }

        private URI uri(String path) {
            return URI.create("http://127.0.0.1:" + port + path);
        }

        private static void respond(HttpExchange exchange, int status, String body)
                throws IOException {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }
    }

    // ═════════════════════════════════════════════════════════════
    // 脱敏（02 §四 第 5 条：适配器的责任）
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("响应文本脱敏")
    class 脱敏 {

        @Test
        @DisplayName("邮箱与长数字串被掩码")
        void 掩码邮箱与数字() {
            String raw = "failed to deliver to zhangsan@example.com (order 1234567890)";

            String cleaned = OutboundTextSanitizer.sanitize(raw);

            assertThat(cleaned).doesNotContain("zhangsan@example.com").contains("***@***");
            assertThat(cleaned).doesNotContain("1234567890");
        }

        @Test
        @DisplayName("⚠️ 控制字符被替换（防止日志注入换行）")
        void 控制字符被清理() {
            String cleaned = OutboundTextSanitizer.sanitize("line1\nline2\ttabbed\r\ninjected");

            assertThat(cleaned).doesNotContain("\n").doesNotContain("\r").doesNotContain("\t");
        }

        @Test
        @DisplayName("null / 空白 → 空串（不返回 null）")
        void 空输入() {
            assertThat(OutboundTextSanitizer.sanitize(null)).isEmpty();
            assertThat(OutboundTextSanitizer.sanitize("   ")).isEmpty();
        }
    }

    /** 一个能计数的桩 resolver（用例 54 靠它才可观测）。 */
    private static final class CountingResolver implements HostResolver {

        private final List<InetAddress> addresses;
        private final boolean fail;
        private int calls;

        private CountingResolver(List<InetAddress> addresses) {
            this(addresses, false);
        }

        private CountingResolver(List<InetAddress> addresses, boolean fail) {
            this.addresses = addresses;
            this.fail = fail;
        }

        @Override
        public List<InetAddress> resolve(String host) throws UnknownHostException {
            calls++;
            if (fail) {
                throw new UnknownHostException(host);
            }
            return addresses;
        }
    }
}
