package com.nexora.monitor.adapter.output.container;

import com.nexora.monitor.domain.model.ContainerMetric;
import com.nexora.monitor.domain.port.ContainerMetricPort;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 容器指标适配器：cAdvisor 的 {@code /metrics}（{@code 00-scope} D5 / {@code 01} D111）。
 *
 * <h2>⚠️⚠️ 为什么要抓<u>两次</u>：CPU / 网络 / IO 都是累计计数器</h2>
 * <p>cAdvisor 的 {@code container_cpu_usage_seconds_total} 等是<strong>计数器</strong>
 * （{@code docs/storage/prometheus.md} 的类型列逐条核实），
 * 官方文档的用法是 {@code rate(...)} —— 而那需要 Prometheus（D2：<strong>不引入</strong>）。
 * → 本适配器<strong>自己抓两个点做差分</strong>：抓一次 → 等
 * {@link #SCRAPE_GAP} → 再抓一次 → 逐容差分。
 * ⚠️ 两次之间用 cAdvisor 的 <strong>housekeeping</strong>（默认 1 秒）决定间隔：
 * 若运维把它调得比本间隔还大，第二次抓到的还是同一个内部样本
 * → <strong>速率会静默偏低/为 0</strong>（已登记为已知限制，见 {@code 00-scope} §9.5）。
 *
 * <h2>⚠️ 差分口径（与 {@code MetricAggregator} 同一条规则）</h2>
 * <ul>
 *   <li>{@code 速率 = Δ值 / Δt}，Δt 用<strong>两次请求之间的墙钟差</strong>近似
 *       （cAdvisor 内部采样时刻无从精确得知；误差与 housekeeping 粒度同量级）；</li>
 *   <li>⚠️ <strong>差分为负 = 计数器重置</strong>（容器重启）→ <strong>丢弃（null），
 *       不取绝对值</strong> —— 取绝对值会造出一个巨大的假尖峰；</li>
 *   <li>缺族 / 值为 {@code NaN} → {@code null}（「不可得」，不是 0）；</li>
 *   <li>容器身份以<strong>第二次抓取</strong>为准（第一次里多出来的=已消失，不输出）；
 *       第二次新出现的（容器刚启动）→ 只给仪表，速率为 {@code null}。</li>
 * </ul>
 *
 * <h2>⚠️ 地址安全模型：与 M10 的心跳同一信任级（{@code ContainerMetricPort} 的 javadoc 已论证）</h2>
 * <p>本条<strong>不</strong>套用 {@code OutboundAddressPolicy}（那是给「用户当场输入的探测目标」
 * 设计的；服务器是<strong>已登记资产</strong>且通常在私网）。本适配器做的四条廉价收敛：
 * <ol>
 *   <li><strong>固定路径</strong> {@code /metrics}（不暴露通用 HTTP 客户端）；</li>
 *   <li>⚠️ <strong>不跟随重定向</strong> —— 跟随会跑到「不在这条服务器记录里」的另一个地址
 *       （3xx 直接按失败处理）；</li>
 *   <li><strong>响应体上限</strong> {@link #MAX_BODY_BYTES}（防一个异常端点拉爆内存）；</li>
 *   <li>连接 / 请求<strong>双超时</strong>；<strong>不带任何凭据、不写任何头</strong>。</li>
 * </ol>
 *
 * <h2>⚠️ 已知代价：一次调用阻塞约 {@link #SCRAPE_GAP} 毫秒</h2>
 * <p>两次抓取之间要等 —— 本类<strong>如实</strong>用 {@code Thread.sleep}
 * （不是异步编排：本模块第一阶段单实例，端点按<strong>单台服务器</strong>查询，
 * 一次请求占一个容器线程约 2 秒可接受）。⚠️ 不缓存「上一次抓取」：
 * 那会让单例 bean 持有<strong>随请求变化</strong>的状态（{@code MEMORY.md} 2.5）。
 */
@Component("monitorHttpContainerMetricAdapter")
public class HttpContainerMetricAdapter implements ContainerMetricPort {

    private static final Logger LOG = LoggerFactory.getLogger(HttpContainerMetricAdapter.class);

    /** 连接超时。 */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);

    /** 单次请求超时（抓取可能几 MB）。 */
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);

    /**
     * 两次抓取的间隔。
     *
     * <p>⚠️ 必须 ≥ cAdvisor 的 housekeeping 间隔（默认 1 秒），否则两次读到同一个内部样本。
     */
    static final Duration SCRAPE_GAP = Duration.ofMillis(2000);

    /** 响应体上限（一台主机几百个容器约几 MB）。 */
    static final int MAX_BODY_BYTES = 16 * 1024 * 1024;

    private static final String METRICS_PATH = "/metrics";

    private static final String CPU_FAMILY = "container_cpu_usage_seconds_total";

    private static final String NETWORK_RX_FAMILY = "container_network_receive_bytes_total";

    private static final String NETWORK_TX_FAMILY = "container_network_transmit_bytes_total";

    private static final String FS_READ_FAMILY = "container_fs_reads_bytes_total";

    private static final String FS_WRITE_FAMILY = "container_fs_writes_bytes_total";

    private final HttpClient httpClient;

    private final Duration scrapeGap;

    /** 构造（用 {@link HttpClient} 的默认配置 + 本类的收敛）。 */
    public HttpContainerMetricAdapter() {
        this(SCRAPE_GAP);
    }

    /**
     * 构造（测试用：把两次抓取的间隔缩短，避免每个用例等 2 秒）。
     *
     * @param scrapeGap 两次抓取的间隔
     */
    HttpContainerMetricAdapter(Duration scrapeGap) {
        this.scrapeGap = scrapeGap;
        this.httpClient = HttpClient.newBuilder()
                // ⚠️ 不跟随重定向：3xx 会让请求跑到记录之外的地址。
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
    }

    @Override
    public Snapshot fetch(Endpoint endpoint) {
        String url = "http://" + endpoint.host() + ":" + endpoint.port() + METRICS_PATH;
        long t1 = System.nanoTime();
        ScrapeResponse first = scrape(url);
        if (!first.ok()) {
            return Snapshot.unavailable(first.failureReason());
        }
        PrometheusTextParser.Scrape s1 = PrometheusTextParser.parse(first.body());
        if (!s1.sawCadvisorFamily()) {
            // 端点活着、但回的不是 cAdvisor 的指标 —— 与「没有容器」是两件事。
            return Snapshot.unavailable("NOT_CADVISOR");
        }
        try {
            Thread.sleep(scrapeGap.toMillis());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return Snapshot.unavailable("INTERRUPTED");
        }
        long t2 = System.nanoTime();
        ScrapeResponse second = scrape(url);
        if (!second.ok()) {
            // ⚠️ 读降级（MEMORY.md 4.3）：拿得到第一次的仪表值，
            //    但速率全部不可得 —— 好过整页「采不到」。
            LOG.warn("M12 容器指标第二次抓取失败（{}），本次只给仪表值、速率为 null", second.failureReason());
            return Snapshot.available(delta(s1, s1, 0));
        }
        PrometheusTextParser.Scrape s2 = PrometheusTextParser.parse(second.body());
        return Snapshot.available(delta(s1, s2, (t2 - t1) / 1_000_000_000.0));
    }

    /**
     * 逐容器算差分（以 {@code s2} 为准）。
     *
     * @param s1        第一次抓取
     * @param s2        第二次抓取（与 {@code s1} 相同表示「第二次失败，只用仪表」）
     * @param dtSeconds 两次请求的墙钟差（秒）；{@code 0} 表示只取仪表
     * @return 容器指标列表（按名字升序）
     */
    private static List<ContainerMetric> delta(
            PrometheusTextParser.Scrape s1, PrometheusTextParser.Scrape s2, double dtSeconds) {
        List<ContainerMetric> metrics = new ArrayList<>();
        for (Map.Entry<String, PrometheusTextParser.Series> entry : s2.containers().entrySet()) {
            PrometheusTextParser.Series b = entry.getValue();
            PrometheusTextParser.Series a = s1.containers().get(entry.getKey());
            Double cpuCores = rate(a, b, CPU_FAMILY, dtSeconds);
            metrics.add(new ContainerMetric(
                    b.containerId(),
                    b.key(),
                    b.image(),
                    // ⚠️ /100：`rate` 给的是「核数」（CPU 秒 / 墙钟秒），
                    //    还要 ×100 才是百分比；多核可超 100（与 `docker stats` 同口径）。
                    cpuCores == null ? null : cpuCores * 100.0,
                    b.memoryUsedBytes(),
                    b.memoryLimitBytes(),
                    rate(a, b, NETWORK_RX_FAMILY, dtSeconds),
                    rate(a, b, NETWORK_TX_FAMILY, dtSeconds),
                    rate(a, b, FS_READ_FAMILY, dtSeconds),
                    rate(a, b, FS_WRITE_FAMILY, dtSeconds),
                    b.restartCount()));
        }
        metrics.sort(Comparator.comparing(ContainerMetric::name));
        return metrics;
    }

    /**
     * 某计数器族的每分钟增量（速率）。
     *
     * <p>⚠️ 两条规则：差分为负（计数器重置）→ {@code null}；
     * 任一抓取点缺该族（{@code NaN}）→ {@code null}。{@code null} 是「不可得」，不是 0。
     *
     * @param a         第一次抓取（可为 {@code null}）
     * @param b         第二次抓取
     * @param family    族名
     * @param dtSeconds 两次请求的墙钟差（秒）
     * @return 每秒速率；不可得时为 {@code null}
     */
    private static Double rate(
            PrometheusTextParser.Series a,
            PrometheusTextParser.Series b,
            String family,
            double dtSeconds) {
        if (a == null || dtSeconds <= 0) {
            return null;
        }
        double second = b.counter(family);
        double first = a.counter(family);
        if (Double.isNaN(second) || Double.isNaN(first)) {
            return null;
        }
        double deltaValue = second - first;
        if (deltaValue < 0) {
            // ⚠️ 计数器重置（容器重启）→ 丢弃，不取绝对值。
            return null;
        }
        return deltaValue / dtSeconds;
    }

    /**
     * 抓一次 {@code /metrics}。
     *
     * @param url 完整 URL
     * @return 抓取响应（成功/失败都走这里）
     */
    private ScrapeResponse scrape(String url) {
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(REQUEST_TIMEOUT)
                    .GET()
                    .build();
        } catch (IllegalArgumentException ex) {
            // host 字段来自 M10 的服务器记录；非法字符（换行等）在这里被 JDK 拒绝。
            return ScrapeResponse.failed("INVALID_URL");
        }
        HttpResponse<InputStream> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (HttpTimeoutException ex) {
            return ScrapeResponse.failed("TIMEOUT");
        } catch (ConnectException ex) {
            return ScrapeResponse.failed("CONNECT_REFUSED");
        } catch (UnknownHostException ex) {
            return ScrapeResponse.failed("UNKNOWN_HOST");
        } catch (IOException ex) {
            return ScrapeResponse.failed("IO_ERROR");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return ScrapeResponse.failed("INTERRUPTED");
        }
        try (InputStream body = response.body()) {
            if (response.statusCode() != 200) {
                return ScrapeResponse.failed("HTTP_" + response.statusCode());
            }
            byte[] bytes = readCapped(body, MAX_BODY_BYTES);
            if (bytes == null) {
                return ScrapeResponse.failed("BODY_TOO_LARGE");
            }
            return ScrapeResponse.ok(new String(bytes, StandardCharsets.UTF_8));
        } catch (IOException ex) {
            return ScrapeResponse.failed("IO_ERROR");
        }
    }

    /**
     * 读到上限为止（超限返回 {@code null}）——
     * ⚠️ 不先读完整流再检查长度：那正是上限要防的事。
     *
     * @param in    输入流
     * @param limit 上限字节数
     * @return 读到的字节；超限时 {@code null}
     * @throws IOException 读失败
     */
    private static byte[] readCapped(InputStream in, int limit) throws IOException {
        byte[] buffer = new byte[8192];
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int total = 0;
        int read;
        while ((read = in.read(buffer)) >= 0) {
            total += read;
            if (total > limit) {
                return null;
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    /**
     * 一次抓取的响应。
     *
     * @param ok            是否成功（HTTP 200 且未超限）
     * @param body          响应体（失败时为 {@code null}）
     * @param failureReason 稳定原因码（成功时为 {@code null}）
     */
    private record ScrapeResponse(boolean ok, String body, String failureReason) {

        static ScrapeResponse ok(String body) {
            return new ScrapeResponse(true, body, null);
        }

        static ScrapeResponse failed(String failureReason) {
            return new ScrapeResponse(false, null, failureReason);
        }
    }
}
