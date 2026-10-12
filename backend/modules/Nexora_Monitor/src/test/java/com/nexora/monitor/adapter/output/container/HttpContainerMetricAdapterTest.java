package com.nexora.monitor.adapter.output.container;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.nexora.monitor.domain.model.ContainerMetric;
import com.nexora.monitor.domain.port.ContainerMetricPort;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link HttpContainerMetricAdapter} 的用例（{@code 09-test-plan} §3.8，用例 533–538）。
 *
 * <h2>⚠️ 为什么用<u>真实 HTTP 桩</u>而不是 mock HttpClient</h2>
 * <p>被测行为的重心全在「两次抓取之间的真实时序」与 HTTP 细节上
 * （状态码、重定向、流中断、连接拒绝）—— mock 掉 HttpClient 等于
 * <strong>把要测的东西换成自己的假设</strong>（{@code MEMORY.md} 2.6：
 * 判定实验要打生产会走的路径）。桩用 JDK 自带的 {@code HttpServer}（零依赖）。
 *
 * <h2>⚠️ 速率断言用<u>比值</u>，不用绝对值</h2>
 * <p>速率的分母 Δt 是<strong>真实墙钟</strong>（两次请求之间），测试无法预知 ——
 * 因此断言两族速率之间的<strong>比值</strong>（同一个 Δt，约掉）。
 * ⚠️ 这正好验证「差分数学」本身；分母的正确性由注入的间隔保证下界。
 */
@DisplayName("M12 cAdvisor 适配器（HttpContainerMetricAdapter）")
class HttpContainerMetricAdapterTest {

    private static final String HEX_A = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    private static final Duration FAST_GAP = Duration.ofMillis(200);

    private HttpServer server;

    private final List<String> requestedPaths = Collections.synchronizedList(new ArrayList<>());

    private final AtomicInteger calls = new AtomicInteger();

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    /** 起一个每次请求依次返回一个 body 的桩（超出后重复最后一个）。 */
    private ContainerMetricPort.Endpoint startStub(List<String> bodies) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/metrics", exchange -> {
            requestedPaths.add(exchange.getRequestURI().getPath());
            int n = calls.getAndIncrement();
            if (n >= bodies.size()) {
                // 第二次之后：直接断开（模拟「第一次能读、第二次起不来了」）。
                exchange.close();
                return;
            }
            byte[] bytes = bodies.get(n).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/plain; charset=utf-8");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return new ContainerMetricPort.Endpoint("127.0.0.1", server.getAddress().getPort());
    }

    private static String line(String family, String name, String extraLabels, String value) {
        String id = "/docker/" + HEX_A;
        String labels = "id=\"" + id + "\",image=\"img\",name=\"" + name + "\""
                + (extraLabels.isEmpty() ? "" : "," + extraLabels);
        return family + "{" + labels + "} " + value + "\n";
    }

    @Test
    @DisplayName("533 ⭐ 两次抓取算速率：比值正确、计数器重置 → null、新容器 → 速率 null")
    void computesRatesAcrossTwoScrapes() throws IOException {
        String first = line("container_cpu_usage_seconds_total", "web", "", "10.0")
                + line("container_cpu_usage_seconds_total", "reset", "", "5.0")
                + line("container_memory_usage_bytes", "web", "", "500")
                + line("container_memory_usage_bytes", "reset", "", "100")
                + line("container_network_receive_bytes_total", "web", "interface=\"eth0\"", "1000")
                + line("container_network_transmit_bytes_total", "web", "interface=\"eth0\"", "2000");
        String second = line("container_cpu_usage_seconds_total", "web", "", "11.0")
                // ⚠️ 计数器重置：变小 → 必须 null（取绝对值会造出假尖峰）
                + line("container_cpu_usage_seconds_total", "reset", "", "1.0")
                + line("container_memory_usage_bytes", "web", "", "600")
                + line("container_memory_usage_bytes", "reset", "", "150")
                + line("container_memory_usage_bytes", "new", "", "7")
                + line("container_network_receive_bytes_total", "web", "interface=\"eth0\"", "3000")
                + line("container_network_transmit_bytes_total", "web", "interface=\"eth0\"", "2500");
        ContainerMetricPort.Endpoint endpoint = startStub(List.of(first, second));

        ContainerMetricPort.Snapshot snapshot =
                new HttpContainerMetricAdapter(FAST_GAP).fetch(endpoint);

        assertThat(snapshot.available()).isTrue();
        assertThat(requestedPaths).as("恰好抓了两次 /metrics").hasSize(2);

        ContainerMetric web = metric(snapshot, "web");
        ContainerMetric reset = metric(snapshot, "reset");
        ContainerMetric fresh = metric(snapshot, "new");

        // ⚠️ 分母 Δt 是真实墙钟 —— 断言**比值**（同一个 Δt，约掉）。
        assertThat(web.networkRxBytesPerSecond() / web.networkTxBytesPerSecond())
                .as("ΔRX=2000 / ΔTX=500 → 比值 4")
                .isCloseTo(4.0, within(1e-6));
        assertThat(web.cpuPercent() / web.networkRxBytesPerSecond())
                .as("Δcpu=1.0 秒 → cpuPercent = 100 × 1.0 / Δt；比值 = 100/2000")
                .isCloseTo(100.0 / 2000.0, within(1e-6));
        assertThat(web.networkRxBytesPerSecond()).as("速率下界（Δt ≤ 1 秒）").isGreaterThan(2000.0);

        assertThat(reset.cpuPercent()).as("计数器重置 → null（不是绝对值）").isNull();
        assertThat(reset.memoryUsedBytes()).as("仪表不受重置影响").isEqualTo(150L);
        assertThat(fresh.cpuPercent()).as("新容器没有基线 → null").isNull();
        assertThat(fresh.networkRxBytesPerSecond()).as("第二次抓取里没有该族 → null").isNull();
        assertThat(fresh.memoryUsedBytes()).isEqualTo(7L);
        assertThat(web.memoryUsedBytes()).as("仪表取第二次抓取").isEqualTo(600L);
    }

    @Test
    @DisplayName("534 ⚠️ 第二次抓取失败 → 降级：仪表保留、速率全 null（读可降级）")
    void secondScrapeFailureDegradesToGaugesOnly() throws IOException {
        ContainerMetricPort.Endpoint endpoint = startStub(List.of(
                line("container_memory_usage_bytes", "web", "", "500")
                        + line("container_cpu_usage_seconds_total", "web", "", "10.0")));

        ContainerMetricPort.Snapshot snapshot =
                new HttpContainerMetricAdapter(FAST_GAP).fetch(endpoint);

        assertThat(snapshot.available()).as("第一次成功 → 仍算可用（降级而非失败）").isTrue();
        ContainerMetric web = metric(snapshot, "web");
        assertThat(web.memoryUsedBytes()).isEqualTo(500L);
        assertThat(web.cpuPercent()).isNull();
        assertThat(web.networkRxBytesPerSecond()).isNull();
    }

    @Test
    @DisplayName("535 ⚠️ 端点不是 cAdvisor（没有 container_/machine_ 族）→ NOT_CADVISOR")
    void nonCadvisorEndpointIsDetected() throws IOException {
        ContainerMetricPort.Endpoint endpoint =
                startStub(List.of("<html>hello</html>", "<html>hello</html>"));

        ContainerMetricPort.Snapshot snapshot =
                new HttpContainerMetricAdapter(FAST_GAP).fetch(endpoint);

        assertThat(snapshot.available()).isFalse();
        assertThat(snapshot.failureReason()).isEqualTo("NOT_CADVISOR");
        assertThat(requestedPaths).as("识别出不是 cAdvisor 后**不再**抓第二次").hasSize(1);
    }

    @Test
    @DisplayName("536 ⚠️ 非 200 → 失败（HTTP 状态码进原因码）")
    void nonSuccessStatusFails() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/metrics", exchange -> {
            byte[] body = "boom".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(500, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();

        ContainerMetricPort.Snapshot snapshot = new HttpContainerMetricAdapter(FAST_GAP)
                .fetch(new ContainerMetricPort.Endpoint("127.0.0.1", server.getAddress().getPort()));

        assertThat(snapshot.available()).isFalse();
        assertThat(snapshot.failureReason()).isEqualTo("HTTP_500");
    }

    @Test
    @DisplayName("537 ⚠️⚠️ 3xx 不跟随重定向 —— 目标地址**从未**被请求")
    void redirectsAreNotFollowed() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/metrics", exchange -> {
            requestedPaths.add(exchange.getRequestURI().getPath());
            exchange.getResponseHeaders().add("Location", "/other");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/other", exchange -> {
            requestedPaths.add(exchange.getRequestURI().getPath());
            byte[] body = line("container_memory_usage_bytes", "x", "", "1")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();

        ContainerMetricPort.Snapshot snapshot = new HttpContainerMetricAdapter(FAST_GAP)
                .fetch(new ContainerMetricPort.Endpoint("127.0.0.1", server.getAddress().getPort()));

        assertThat(snapshot.available()).isFalse();
        assertThat(snapshot.failureReason()).isEqualTo("HTTP_302");
        assertThat(requestedPaths).as("重定向目标不在服务器记录里 → 绝不触碰").containsOnly("/metrics");
    }

    @Test
    @DisplayName("538 连不上（端口没人监听）→ CONNECT_REFUSED（且不超时挂住）")
    void connectionRefusedIsReported() throws IOException {
        // 先占一个端口再放掉 —— 得到的端口号可以确定「没人监听」。
        HttpServer probe = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        probe.start();
        int deadPort = probe.getAddress().getPort();
        probe.stop(0);

        ContainerMetricPort.Snapshot snapshot = new HttpContainerMetricAdapter(FAST_GAP)
                .fetch(new ContainerMetricPort.Endpoint("127.0.0.1", deadPort));

        assertThat(snapshot.available()).isFalse();
        assertThat(snapshot.failureReason()).isEqualTo("CONNECT_REFUSED");
        assertThat(snapshot.containers()).isEmpty();
    }

    /** 从快照里按名字取一个容器（找不到直接失败）。 */
    private static ContainerMetric metric(ContainerMetricPort.Snapshot snapshot, String name) {
        Optional<ContainerMetric> found = snapshot.containers().stream()
                .filter(metric -> metric.name().equals(name))
                .findFirst();
        assertThat(found).as("快照里应有容器 %s", name).isPresent();
        return found.orElseThrow();
    }
}
