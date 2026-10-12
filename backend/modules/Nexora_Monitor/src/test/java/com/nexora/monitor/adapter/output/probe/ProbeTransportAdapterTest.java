package com.nexora.monitor.adapter.output.probe;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.core.common.net.HostResolver;
import com.nexora.monitor.domain.model.Probe;
import com.nexora.monitor.domain.model.ProbeKind;
import com.nexora.monitor.domain.model.ProbeResult;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.UnknownHostException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 探测传输适配器的用例（{@code 09-test-plan.md} 用例 346–358）。
 *
 * <h2>⚠️⚠️ 本类刻意分成两组，因为「能不能连」与「怎么连」是两个可测单元</h2>
 * <table border="1">
 *   <caption>两组用例</caption>
 *   <tr><th>组</th><th>打哪个入口</th><th>能证明什么</th></tr>
 *   <tr><td>{@link PolicyGate}</td><td>{@code execute(...)}（完整路径）</td>
 *       <td>出站策略<strong>真的在拦</strong>、解析<strong>只发生一次</strong></td></tr>
 *   <tr><td>{@link Mechanism}</td><td>包内可见的 {@code probeHttp} / {@code probeSocket}</td>
 *       <td>HTTP / TCP 的<strong>超时、状态码、连接失败</strong>怎么被翻译成结果</td></tr>
 * </table>
 * ⚠️ <strong>为什么不合成一组</strong>：要测 HTTP 2xx 就得先有一个<strong>监听中的本地服务</strong>，
 * 而本地地址<strong>正是出站策略要拦的</strong> —— 合成一组就必须
 * 「为测试给安全策略开一个允许回环的口子」，而那个口子会变成
 * <strong>生产里的绕过路径</strong>（{@code MEMORY.md} 2.6）。
 * <p>→ 因此第二组<strong>直接打机制方法</strong>，第一组<strong>只打完整路径</strong>。
 */
@DisplayName("M12 探测传输（09-test-plan 用例 346–358）")
class ProbeTransportAdapterTest {

    private static final Instant AT = Instant.parse("2026-10-12T04:00:00Z");

    /** 一个可控的域名解析器（⚠️ 与真实网络完全无关）。 */
    private static final class StubResolver implements HostResolver {

        private final Map<String, List<InetAddress>> answers;
        private final AtomicInteger calls = new AtomicInteger();
        private boolean failWithUnknownHost;

        StubResolver(Map<String, List<InetAddress>> answers) {
            this.answers = answers;
        }

        @Override
        public List<InetAddress> resolve(String host) throws UnknownHostException {
            calls.incrementAndGet();
            if (failWithUnknownHost) {
                throw new UnknownHostException(host);
            }
            return answers.getOrDefault(host, List.of());
        }
    }

    /** 造一个已持久化的探测项（{@code id} 必须非空 —— 探测记录需要它）。 */
    private static Probe probe(ProbeKind kind, String target, int timeoutMillis) {
        return Probe.restore(
                7L, 1L, kind.requiresServer() ? 42L : null, kind, target,
                60, timeoutMillis, 3, true, "tester", AT, "tester", AT, 0L);
    }

    private static InetAddress address(String literal) throws UnknownHostException {
        return InetAddress.getByName(literal);
    }

    @Nested
    @DisplayName("⭐ 出站策略闸门（打完整路径 execute）")
    class PolicyGate {

        @Test
        @DisplayName("346 目标解析到 127.0.0.1 → 拒绝，且**不发出站请求**")
        void blocksLoopback() throws Exception {
            StubResolver resolver = new StubResolver(
                    Map.of("internal.example", List.of(address("127.0.0.1"))));
            ProbeTransportAdapter adapter = new ProbeTransportAdapter(resolver);

            ProbeResult result = adapter.execute(
                    probe(ProbeKind.HTTP, "http://internal.example/health", 500), AT);

            assertThat(result.success()).isFalse();
            assertThat(result.failureReason())
                    .isEqualTo(ProbeTransportAdapter.REASON_TARGET_BLOCKED);
            // ⚠️ 失败原因里**不记具体 IP** —— 记了等于给攻击者一个探测内网的 oracle。
            assertThat(result.failureReason()).doesNotContain("127.0.0.1");
        }

        @Test
        @DisplayName("347 云元数据地址 169.254.169.254 → 拒绝")
        void blocksCloudMetadata() throws Exception {
            StubResolver resolver = new StubResolver(
                    Map.of("metadata.example", List.of(address("169.254.169.254"))));
            ProbeTransportAdapter adapter = new ProbeTransportAdapter(resolver);

            ProbeResult result = adapter.execute(
                    probe(ProbeKind.HTTP, "http://metadata.example/latest", 500), AT);

            assertThat(result.failureReason())
                    .isEqualTo(ProbeTransportAdapter.REASON_TARGET_BLOCKED);
        }

        @Test
        @DisplayName("348 IPv4-mapped 的 ::ffff:127.0.0.1 → 拒绝（只判「是不是 IPv6」会放过它）")
        void blocksIpv4MappedLoopback() throws Exception {
            StubResolver resolver = new StubResolver(
                    Map.of("mapped.example", List.of(address("::ffff:127.0.0.1"))));
            ProbeTransportAdapter adapter = new ProbeTransportAdapter(resolver);

            ProbeResult result = adapter.execute(
                    probe(ProbeKind.HTTP, "http://mapped.example/", 500), AT);

            assertThat(result.failureReason())
                    .as("归一化后的形式也要一起判")
                    .isEqualTo(ProbeTransportAdapter.REASON_TARGET_BLOCKED);
        }

        @Test
        @DisplayName("349 ⚠️ 一条公网 + 一条内网 → **全部结果都要校验** → 拒绝")
        void validatesEveryResolvedAddress() throws Exception {
            StubResolver resolver = new StubResolver(Map.of(
                    "mixed.example",
                    List.of(address("93.184.216.34"), address("10.0.0.5"))));
            ProbeTransportAdapter adapter = new ProbeTransportAdapter(resolver);

            ProbeResult result = adapter.execute(
                    probe(ProbeKind.HTTP, "http://mixed.example/", 500), AT);

            assertThat(result.failureReason())
                    .as("只看第一条会让内网地址从第二条溜进来")
                    .isEqualTo(ProbeTransportAdapter.REASON_TARGET_BLOCKED);
        }

        @Test
        @DisplayName("350 域名**只解析一次**（防 TOCTOU）")
        void resolvesExactlyOnce() throws Exception {
            StubResolver resolver = new StubResolver(
                    Map.of("internal.example", List.of(address("127.0.0.1"))));
            ProbeTransportAdapter adapter = new ProbeTransportAdapter(resolver);

            adapter.execute(probe(ProbeKind.HTTP, "http://internal.example/", 500), AT);

            assertThat(resolver.calls.get()).as("解析两次会让「校验的」与「连的」可能不是同一个")
                    .isEqualTo(1);
        }

        @Test
        @DisplayName("356 DNS 失败是**结果**不是异常 → failureReason = DNS_FAILED，方法正常返回")
        void dnsFailureIsAResult() {
            StubResolver resolver = new StubResolver(Map.of());
            resolver.failWithUnknownHost = true;
            ProbeTransportAdapter adapter = new ProbeTransportAdapter(resolver);

            ProbeResult result = adapter.execute(
                    probe(ProbeKind.HTTP, "http://nope.example/", 500), AT);

            assertThat(result.success()).isFalse();
            assertThat(result.failureReason()).isEqualTo(ProbeTransportAdapter.REASON_DNS_FAILED);
        }

        @Test
        @DisplayName("解析成功但一条结果都没有 → 当作解析失败（不是「成功」）")
        void emptyResolutionIsFailure() {
            StubResolver resolver = new StubResolver(Map.of());
            ProbeTransportAdapter adapter = new ProbeTransportAdapter(resolver);

            ProbeResult result = adapter.execute(
                    probe(ProbeKind.HTTP, "http://empty.example/", 500), AT);

            assertThat(result.success()).isFalse();
            assertThat(result.failureReason()).isEqualTo(ProbeTransportAdapter.REASON_DNS_FAILED);
        }

        @Test
        @DisplayName("TCP 目标同样过闸门（不是只有 HTTP 才校验）")
        void socketProbeAlsoGoesThroughTheGate() throws Exception {
            StubResolver resolver = new StubResolver(
                    Map.of("db.internal", List.of(address("10.1.2.3"))));
            ProbeTransportAdapter adapter = new ProbeTransportAdapter(resolver);

            ProbeResult result = adapter.execute(
                    probe(ProbeKind.TCP, "db.internal:5432", 500), AT);

            assertThat(result.failureReason())
                    .isEqualTo(ProbeTransportAdapter.REASON_TARGET_BLOCKED);
        }
    }

    @Nested
    @DisplayName("HTTP / TCP 机制（直接打 probeHttp / probeSocket）")
    class Mechanism {

        private HttpServer server;
        private ProbeTransportAdapter adapter;

        /** 起一个本地 HTTP 服务（端口用 0 —— 随机端口，避免撞端口导致的假失败）。 */
        private void startServer(int statusCode, long sleepMillis) throws IOException {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                if (sleepMillis > 0) {
                    try {
                        Thread.sleep(sleepMillis);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                }
                exchange.sendResponseHeaders(statusCode, -1);
                exchange.close();
            });
            server.start();
            // ⚠️ 出站策略的桩在这里**故意**不参与 —— 本组测的是「怎么连」。
            adapter = new ProbeTransportAdapter(new StubResolver(Map.of()));
        }

        /** 本地服务的 URL。 */
        private String url(String path) {
            return "http://127.0.0.1:" + server.getAddress().getPort() + path;
        }

        @AfterEach
        void stopServer() {
            if (server != null) {
                server.stop(0);
            }
        }

        @Test
        @DisplayName("353 HTTP 2xx → success = true，并带上状态码与耗时")
        void http2xxIsSuccess() throws Exception {
            startServer(200, 0);

            ProbeResult result = adapter.probeHttp(probe(ProbeKind.HTTP, url("/"), 2000), AT);

            assertThat(result.success()).isTrue();
            assertThat(result.statusCode()).isEqualTo(200);
            assertThat(result.latencyMs()).isNotNull().isGreaterThanOrEqualTo(0);
            assertThat(result.failureReason()).isNull();
        }

        @Test
        @DisplayName("354 HTTP 5xx → success = false 且带 failureReason（不是异常）")
        void http5xxIsFailure() throws Exception {
            startServer(503, 0);

            ProbeResult result = adapter.probeHttp(probe(ProbeKind.HTTP, url("/"), 2000), AT);

            assertThat(result.success()).isFalse();
            assertThat(result.statusCode()).isEqualTo(503);
            assertThat(result.failureReason()).isEqualTo(ProbeTransportAdapter.REASON_HTTP_STATUS);
        }

        @Test
        @DisplayName("⚠️ 3xx 也算失败（**不跟随重定向** —— 跟随会让已校验的地址被目标方换掉）")
        void redirectIsFailure() throws Exception {
            startServer(302, 0);

            ProbeResult result = adapter.probeHttp(probe(ProbeKind.HTTP, url("/"), 2000), AT);

            assertThat(result.success()).isFalse();
            assertThat(result.failureReason()).isEqualTo(ProbeTransportAdapter.REASON_HTTP_STATUS);
        }

        @Test
        @DisplayName("355 HTTP 超时 → success = false，且**在超时内返回**（不挂住调度线程）")
        void httpTimeout() throws Exception {
            startServer(200, 3000);

            long startedAt = System.nanoTime();
            ProbeResult result = adapter.probeHttp(probe(ProbeKind.HTTP, url("/"), 400), AT);
            long elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L;

            assertThat(result.success()).isFalse();
            assertThat(result.failureReason()).isEqualTo(ProbeTransportAdapter.REASON_TIMEOUT);
            // ⚠️ 断言「没有等满 3 秒」—— 超时没生效时它会等到服务端自己回。
            assertThat(elapsedMs).as("超时必须真的生效").isLessThan(2500L);
        }

        @Test
        @DisplayName("357 TCP 端口不通 → success = false（**不是异常**）")
        void tcpConnectionRefused() throws Exception {
            // 拿一个**没人监听**的端口：先绑再关。
            int freePort;
            try (ServerSocket socket = new ServerSocket(0)) {
                freePort = socket.getLocalPort();
            }
            ProbeTransportAdapter tcpAdapter =
                    new ProbeTransportAdapter(new StubResolver(Map.of()));

            ProbeResult result = tcpAdapter.probeSocket(
                    probe(ProbeKind.TCP, "127.0.0.1:" + freePort, 1000),
                    AT,
                    InetAddress.getLoopbackAddress());

            assertThat(result.success()).isFalse();
            assertThat(result.failureReason()).isNotNull();
        }

        @Test
        @DisplayName("TCP 端口通 → success = true")
        void tcpConnectionSucceeds() throws Exception {
            try (ServerSocket listening = new ServerSocket(0)) {
                ProbeTransportAdapter tcpAdapter =
                        new ProbeTransportAdapter(new StubResolver(Map.of()));

                ProbeResult result = tcpAdapter.probeSocket(
                        probe(ProbeKind.TCP, "127.0.0.1:" + listening.getLocalPort(), 2000),
                        AT,
                        InetAddress.getLoopbackAddress());

                assertThat(result.success()).isTrue();
                assertThat(result.failureReason()).isNull();
            }
        }
    }
}
