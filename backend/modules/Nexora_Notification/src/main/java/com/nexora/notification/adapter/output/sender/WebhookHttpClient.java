package com.nexora.notification.adapter.output.sender;

import com.nexora.notification.domain.model.DeliveryOutcome;
import com.nexora.notification.domain.port.DeliveryResult;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * Webhook 的 HTTP 调用（{@code 01-module-design} D105 的<strong>第 3、4 道闸</strong>）。
 *
 * <h2>⚠️⚠️ 它<u>不做</u> IP 校验 —— 那是 {@link WebhookChannelTransport} 的职责</h2>
 * <p>分开的理由有两条，都很实际：
 * <ol>
 *   <li><strong>可测性</strong>：IP 校验是<strong>纯函数</strong>（{@link com.nexora.core.common.net.OutboundAddressPolicy}），
 *       而 HTTP 机制（超时 / 不跟随重定向 / 响应体上限）必须打一个<strong>真实的 HTTP 服务</strong>。
 *       混在一起会让「测 HTTP 机制」被迫先绕开 IP 校验（那正是最不该被绕开的一层）；</li>
 *   <li><strong>职责</strong>：「能不能连」与「怎么连」是两件事。</li>
 * </ol>
 *
 * <h2>⚠️ 三道具体的防护</h2>
 * <table>
 *   <tr><th>#</th><th>防护</th><th>为什么</th></tr>
 *   <tr><td>3</td><td>{@code timeout} + 响应体上限</td>
 *       <td>没有超时会被慢响应拖死；没有上限会被超大响应撑爆内存
 *           （⚠️ 必须是<strong>读满上限即停</strong>，不是读完全部再截断）</td></tr>
 *   <tr><td>4</td><td>{@code Redirect.NEVER}</td>
 *       <td>⚠️ <strong>跟随重定向会绕过 IP 校验</strong> ——
 *           第一次请求的地址是校验过的，302 指向的地址<strong>没校验过</strong></td></tr>
 * </table>
 *
 * <p>⚠️ <strong>本类遵守端口契约：失败用返回值表达，不让异常穿出</strong>（{@code MEMORY.md} 4.17）。
 */
@Component
class WebhookHttpClient {

    /** 建立连接的超时（比整体超时短 —— 连不上不该等满）。 */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);

    /** 单次读取的缓冲区上限。 */
    private static final int READ_CHUNK = 8 * 1024;

    /** ⚠️ {@code Redirect.NEVER} 是第 4 道闸，写在<strong>构造</strong>里而不是每个请求里。 */
    private final HttpClient client =
            HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .connectTimeout(CONNECT_TIMEOUT)
                    .build();

    /**
     * POST 一个 JSON 负载。
     *
     * @param uri          目标地址（已通过第 1、2 道闸）
     * @param body         负载
     * @param timeout      整体超时
     * @param maxBodyBytes 响应体读取上限（字节）
     * @return 投递结果（<strong>不抛异常</strong>）
     */
    DeliveryResult post(URI uri, String body, Duration timeout, int maxBodyBytes) {
        HttpRequest request;
        try {
            request =
                    HttpRequest.newBuilder(uri)
                            .timeout(timeout)
                            .header("Content-Type", "application/json; charset=utf-8")
                            .POST(
                                    HttpRequest.BodyPublishers.ofString(
                                            body, StandardCharsets.UTF_8))
                            .build();
        } catch (IllegalArgumentException ex) {
            // 例如 URI 含非法字符 —— 这是**请求构造**失败，不是网络失败
            return DeliveryResult.failed(
                    DeliveryOutcome.of("INVALID_REQUEST", "Webhook 请求构造失败"));
        }

        try {
            HttpResponse<InputStream> response =
                    client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            String snippet;
            try (InputStream in = response.body()) {
                snippet = readLimited(in, maxBodyBytes);
            }
            int status = response.statusCode();
            String detail =
                    OutboundTextSanitizer.sanitize("HTTP " + status + " " + snippet);
            DeliveryOutcome outcome = DeliveryOutcome.of(String.valueOf(status), detail);
            return status >= 200 && status < 300
                    ? DeliveryResult.ok(outcome)
                    : DeliveryResult.failed(outcome);
        } catch (HttpTimeoutException ex) {
            return DeliveryResult.failed(DeliveryOutcome.of("TIMEOUT", "Webhook 请求超时"));
        } catch (IOException ex) {
            // ⚠️ 只记异常**类名**，不记 message —— 它可能带出目标地址与内部细节
            return DeliveryResult.failed(
                    DeliveryOutcome.of("IO_ERROR", "Webhook 请求失败：" + ex.getClass().getSimpleName()));
        } catch (InterruptedException ex) {
            // ⚠️ 必须恢复中断标志，否则中断会被静默吞掉
            Thread.currentThread().interrupt();
            return DeliveryResult.failed(
                    DeliveryOutcome.of("INTERRUPTED", "Webhook 请求被中断"));
        }
    }

    /**
     * <strong>读满上限即停</strong>（不是读完全部再截断）。
     *
     * <p>⚠️ 这个区别是实打实的：读完全部再截断，一个 10 GB 的响应已经进了内存。
     *
     * @param in  响应流（调用方负责关闭）
     * @param max 上限（字节）
     * @return 读到的内容（已按 UTF-8 解码）
     * @throws IOException 读取失败
     */
    private static String readLimited(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(max, READ_CHUNK));
        byte[] buffer = new byte[READ_CHUNK];
        int remaining = max;
        while (remaining > 0) {
            int read = in.read(buffer, 0, Math.min(buffer.length, remaining));
            if (read < 0) {
                break;
            }
            out.write(buffer, 0, read);
            remaining -= read;
        }
        return out.toString(StandardCharsets.UTF_8);
    }
}
