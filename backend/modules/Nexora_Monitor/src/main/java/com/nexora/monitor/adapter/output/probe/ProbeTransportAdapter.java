package com.nexora.monitor.adapter.output.probe;

import com.nexora.core.common.net.HostResolver;
import com.nexora.core.common.net.OutboundAddressPolicy;
import com.nexora.monitor.domain.model.Probe;
import com.nexora.monitor.domain.model.ProbeKind;
import com.nexora.monitor.domain.model.ProbeResult;
import com.nexora.monitor.domain.model.SocketProbeTarget;
import com.nexora.monitor.domain.port.ProbeTransport;
import java.io.IOException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 探测传输适配器（{@code 01-module-design.md} D105 / D106）。
 *
 * <h2>⚠️⚠️ 四道闸，缺一不可（D105 逐条落在这里）</h2>
 * <pre>
 * ① 形状校验（值对象构造器）        ← 已在 Probe 聚合里做过
 *       ↓
 * ② HostResolver.resolve()          ← ⚠️ **只解析一次**
 *       ↓
 * ③ 逐条 OutboundAddressPolicy.isBlocked()   ← ⚠️ **全部结果都要校验**
 *       ↓
 * ④ 连接用**已校验的那个 IP**
 * </pre>
 * ⚠️ ②③④ <strong>全部复用 Core</strong>（{@code com.nexora.core.common.net}，
 * {@code ROADMAP} §5.5 的 TD-12 上提后的<strong>唯一实现</strong>）——
 * <strong>本模块<u>不</u>自建</strong>。
 *
 * <h2>⚠️⚠️ ④ 在本实现里「能做的做到了、做不到的如实登记」</h2>
 * <table border="1">
 *   <caption>两种探测的差别</caption>
 *   <tr><th>类型</th><th>连接目标</th></tr>
 *   <tr><td>{@code TCP} / {@code PORT}</td>
 *       <td>✅ <strong>直连「已校验的那个 IP」</strong> —— 全程<strong>不再解析</strong>，
 *           DNS 重绑定（TOCTOU）在这条路径上<strong>不存在</strong></td></tr>
 *   <tr><td>{@code HTTP}</td>
 *       <td>⚠️ 走 {@link HttpClient}，它<strong>会自己再解析一次</strong> ——
 *           因此这里是「<strong>校验一次 + 立即请求</strong>」。
 *           ⚠️ <strong>如实登记</strong>（与 M20 的 Webhook 出站同一处已知偏离）：
 *           要做到严格「连已校验的 IP」，需要在 TLS 握手时保留 SNI，
 *           而标准 {@code HttpClient} <strong>不提供</strong>这个接缝。</td></tr>
 * </table>
 *
 * <h2>⚠️⚠️ 失败一律用<u>返回值</u>表达（{@code MEMORY.md} 4.17）</h2>
 * <p>「连不上」<strong>正是探测要测的东西</strong>，不是异常。
 * ⚠️ 且失败原因里<strong>不记具体 IP</strong> —— 记了等于给攻击者一个探测内网的 oracle
 * （与 M20 的 Webhook 出站同一条纪律）。
 */
@Component("monitorProbeTransportAdapter")
public class ProbeTransportAdapter implements ProbeTransport {

    private static final Logger LOG = LoggerFactory.getLogger(ProbeTransportAdapter.class);

    // ── 失败原因码（≤ 64 字符，落库 probe_result.failure_reason）──────────
    /** 域名解析失败。 */
    static final String REASON_DNS_FAILED = "DNS_FAILED";

    /** 目标解析到内网 / 回环 / 链路本地段，<strong>未发出站请求</strong>。 */
    static final String REASON_TARGET_BLOCKED = "TARGET_BLOCKED";

    /** 在超时内没有完成。 */
    static final String REASON_TIMEOUT = "TIMEOUT";

    /** 连接被拒绝（端口没开 / 对端主动拒）。 */
    static final String REASON_CONNECT_REFUSED = "CONNECT_REFUSED";

    /** HTTP 状态码不在 2xx。 */
    static final String REASON_HTTP_STATUS = "HTTP_STATUS";

    /** 其它 I/O 失败。 */
    static final String REASON_IO_ERROR = "IO_ERROR";

    private final HostResolver hostResolver;
    private final HttpClient httpClient;

    /**
     * 构造。
     *
     * @param hostResolver 域名解析器（⚠️ 注入而不是直接调 {@code InetAddress} ——
     *                     它是<strong>可注入的桩点</strong>，测试靠它脱离网络）
     */
    public ProbeTransportAdapter(HostResolver hostResolver) {
        this.hostResolver = hostResolver;
        this.httpClient = HttpClient.newBuilder()
                // ⚠️ **不跟随重定向**：跟随会让「已校验的公网地址」变成
                //    「由目标方指定的另一个地址」（SSRF 的经典绕过）。
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public ProbeResult execute(Probe probe, Instant now) {
        // ── 第 2 道闸：解析（⚠️ 只解析一次）────────────────────────────
        List<InetAddress> addresses;
        try {
            addresses = hostResolver.resolve(probe.target().host());
        } catch (UnknownHostException ex) {
            // ⚠️ DNS 失败是「结果」不是异常 —— 方法**正常返回**（用例 356）。
            return failure(probe, now, null, null, REASON_DNS_FAILED);
        }
        // ── 第 3 道闸：**全部**解析结果都要校验 ────────────────────────
        for (InetAddress address : addresses) {
            if (OutboundAddressPolicy.isBlocked(address)) {
                // ⚠️ 只记「被拒」，**不记具体 IP**（不给内网探测的 oracle）。
                LOG.debug("M12 探测被出站策略拒绝：probeId={}, kind={}", probe.id(), probe.kind());
                return failure(probe, now, null, null, REASON_TARGET_BLOCKED);
            }
        }
        if (addresses.isEmpty()) {
            // 解析成功但一条结果都没有 —— 当作解析失败（不是「成功」）。
            return failure(probe, now, null, null, REASON_DNS_FAILED);
        }
        // ── 第 4 道闸：连接 ───────────────────────────────────────────
        return probe.kind() == ProbeKind.HTTP
                ? probeHttp(probe, now)
                : probeSocket(probe, now, addresses.get(0));
    }

    /**
     * HTTP 探测。
     *
     * <p>⚠️ <strong>包内可见（不是 {@code private}）是为了让测试<u>直接</u>打它</strong> ——
     * 否则测「HTTP 2xx / 5xx / 超时」就必须先绕开出站策略，
     * 而那正是<strong>最不该被绕开的一层</strong>
     * （{@code MEMORY.md} 2.6：「能不能连」与「怎么连」要拆成两个可测单元，
     * 且<strong>不为测试给安全策略开「允许回环」的口子</strong>）。
     *
     * @param probe 探测项
     * @param now   时刻
     * @return 结果
     */
    ProbeResult probeHttp(Probe probe, Instant now) {
        long startedAt = System.nanoTime();
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(probe.target().value()))
                    .timeout(Duration.ofMillis(probe.timeoutMillis()))
                    .GET()
                    .build();
            HttpResponse<Void> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            int latencyMs = elapsedMillis(startedAt);
            int status = response.statusCode();
            // ⚠️ 只有 2xx 算成功（用例 353/354）—— 3xx 不跟随，因此也是失败。
            return status >= 200 && status < 300
                    ? ProbeResult.success(probe.tenantId(), probe.id(), now, latencyMs, status)
                    : failure(probe, now, latencyMs, status, REASON_HTTP_STATUS);
        } catch (HttpTimeoutException ex) {
            return failure(probe, now, elapsedMillis(startedAt), null, REASON_TIMEOUT);
        } catch (ConnectException ex) {
            return failure(probe, now, elapsedMillis(startedAt), null, REASON_CONNECT_REFUSED);
        } catch (IOException ex) {
            return failure(probe, now, elapsedMillis(startedAt), null, REASON_IO_ERROR);
        } catch (InterruptedException ex) {
            // ⚠️ 恢复中断标志 —— 吞掉它会让「应用正在关闭」这件事传不下去。
            Thread.currentThread().interrupt();
            return failure(probe, now, elapsedMillis(startedAt), null, REASON_IO_ERROR);
        }
    }

    /**
     * TCP / PORT 探测（<strong>直连已校验的 IP，不再解析</strong>）。
     *
     * <p>⚠️ <strong>包内可见是为了让测试直接打它</strong>（与 {@link #probeHttp} 同一条理由）。
     *
     * @param probe     探测项
     * @param now       时刻
     * @param validated 已通过出站策略的地址
     * @return 结果
     */
    ProbeResult probeSocket(Probe probe, Instant now, InetAddress validated) {
        SocketProbeTarget target = (SocketProbeTarget) probe.target();
        long startedAt = System.nanoTime();
        // try-with-resources：无论成功失败都关掉，避免探测频率高时耗尽句柄。
        try (Socket socket = new Socket()) {
            socket.connect(
                    new InetSocketAddress(validated, target.port()), probe.timeoutMillis());
            return ProbeResult.success(
                    probe.tenantId(), probe.id(), now, elapsedMillis(startedAt), null);
        } catch (java.net.SocketTimeoutException ex) {
            return failure(probe, now, elapsedMillis(startedAt), null, REASON_TIMEOUT);
        } catch (ConnectException ex) {
            return failure(probe, now, elapsedMillis(startedAt), null, REASON_CONNECT_REFUSED);
        } catch (IOException ex) {
            return failure(probe, now, elapsedMillis(startedAt), null, REASON_IO_ERROR);
        }
    }

    /**
     * 造一条失败结果。
     *
     * @param probe         探测项
     * @param now           时刻
     * @param latencyMs     耗时，可为 {@code null}
     * @param statusCode    状态码，可为 {@code null}
     * @param failureReason 失败原因
     * @return 结果
     */
    private static ProbeResult failure(
            Probe probe, Instant now, Integer latencyMs, Integer statusCode, String failureReason) {
        return ProbeResult.failure(
                probe.tenantId(), probe.id(), now, latencyMs, statusCode, failureReason);
    }

    /**
     * 从 {@code nanoTime} 起点算耗时（毫秒）。
     *
     * @param startedAt {@code System.nanoTime()} 的起点
     * @return 毫秒数（<strong>≥ 0</strong>）
     */
    private static int elapsedMillis(long startedAt) {
        return (int) Math.max(0L, (System.nanoTime() - startedAt) / 1_000_000L);
    }
}
