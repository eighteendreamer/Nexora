package com.nexora.log.adapter.output.loki;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Loki 的 HTTP 客户端（<strong>自写，不引 SDK</strong> —— {@code 01} D105/D2）。
 *
 * <h2>⚠️⚠️ 为什么不用官方 SDK</h2>
 * <p>① Loki 是 <strong>AGPL-3.0</strong>：网络调用不传染、<strong>链接 SDK 会</strong>
 * （{@code 08-reference-projects.md} §4.5 第 3 条）；② 版本兼容面自持
 * （{@code java.net.http} 是 JDK 自带的）。
 *
 * <h2>⚠️⚠️ {@code X-Scope-OrgID} 只从服务端上下文取</h2>
 * <p>它 = 租户 id（{@code 01} D4）——<strong>前端永远传不了</strong>。
 * 本客户端把它作为<strong>显式参数</strong>（不给默认值、不读全局），
 * 让「哪一个请求带了哪个租户」在类型上可见。
 *
 * <h2>⚠️ 超时是硬边界</h2>
 * <p>连接 5s / 请求 30s：Loki 慢时宁可降级（检索）或跳过本轮（评估），
 * <strong>不能把平台的线程拖住</strong>。
 */
@Component("lokiHttp")
public class LokiHttp {

    /** 单例 HTTP 客户端（连接池与线程由 JDK 管理）。 */
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private final String baseUrl;

    /**
     * 构造。
     *
     * @param baseUrl Loki 根地址（部署级配置：{@code nexora.log.loki.url}）
     */
    public LokiHttp(@Value("${nexora.log.loki.url:http://127.0.0.1:3100}") String baseUrl) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    /**
     * 发一个 GET（查询参数会被 URL 编码）。
     *
     * @param path   路径（以 {@code /} 开头）
     * @param orgId  租户 id（{@code X-Scope-OrgID}）
     * @param params 查询参数
     * @return 响应（状态码 + 文本体）
     * @throws IOException          传输失败（不可达 / 超时）
     * @throws InterruptedException 线程被中断
     */
    public HttpResponse<String> get(String path, String orgId, Map<String, String> params)
            throws IOException, InterruptedException {
        StringBuilder url = new StringBuilder(baseUrl).append(path);
        if (!params.isEmpty()) {
            url.append('?');
            boolean first = true;
            for (Map.Entry<String, String> entry : params.entrySet()) {
                if (!first) {
                    url.append('&');
                }
                url.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                        .append('=')
                        .append(URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8));
                first = false;
            }
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(url.toString()))
                .timeout(Duration.ofSeconds(30))
                .header("X-Scope-OrgID", orgId)
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    /**
     * 发一个 POST。
     *
     * @param path      路径
     * @param orgId     租户 id（{@code X-Scope-OrgID}）
     * @param body      请求体
     * @param gzip      {@code true} 时设置 {@code Content-Encoding: gzip}（体须已压缩 —— D105）
     * @param contentType 内容类型
     * @return 响应
     * @throws IOException          传输失败
     * @throws InterruptedException 线程被中断
     */
    public HttpResponse<String> post(
            String path, String orgId, byte[] body, boolean gzip, String contentType)
            throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(Duration.ofSeconds(30))
                .header("X-Scope-OrgID", orgId)
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body));
        if (gzip) {
            builder.header("Content-Encoding", "gzip");
        }
        return httpClient.send(
                builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
