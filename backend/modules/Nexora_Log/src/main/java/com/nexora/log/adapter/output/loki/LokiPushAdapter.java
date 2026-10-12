package com.nexora.log.adapter.output.loki;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.domain.model.LogLine;
import com.nexora.log.domain.model.LogStream;
import com.nexora.log.domain.port.LogIngestPort;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Loki 推送适配器（{@code POST /loki/api/v1/push}）。
 *
 * <h2>⚠️⚠️ 时间戳必须是<u>纳秒字符串</u></h2>
 * <p>✅ E1 实测：<strong>数字时间戳 → 400</strong>（Loki 文档的坑，已实测确认）。
 * 本适配器把 {@link java.time.Instant} 拼成 {@code epochSecond * 1e9 + nano} 的
 * <strong>字符串</strong>。
 *
 * <h2>⚠️ 批量 + gzip + 有限重试（{@code 01} D105）</h2>
 * <ul>
 *   <li>一次 push 装一轮的多个流（调用方已按 {@code (tenant, labels)} 分组）；</li>
 *   <li>{@code Content-Encoding: gzip}（日志体量大，白拿的带宽优化）；</li>
 *   <li>重试 <strong>3</strong> 次 + 退避；全部失败 → 抛异常 →
 *       调用方<strong>不推进游标</strong>（at-least-once，宁可重复不丢）。</li>
 * </ul>
 */
@Component("lokiPushAdapter")
public class LokiPushAdapter implements LogIngestPort {

    private static final Logger log = LoggerFactory.getLogger(LokiPushAdapter.class);

    /** 重试次数（含首次）。 */
    private static final int MAX_ATTEMPTS = 3;

    /** 退避基数（毫秒）——第 n 次等待 n * 基数。 */
    private static final long BACKOFF_MILLIS = 200L;

    private final LokiHttp lokiHttp;
    private final JsonMapper jsonMapper;

    /**
     * 构造。
     *
     * @param lokiHttp     Loki 客户端
     * @param jsonMapper   JSON 序列化器（Jackson 3；与 M10 的心跳同一注入方式）
     */
    public LokiPushAdapter(LokiHttp lokiHttp, JsonMapper jsonMapper) {
        this.lokiHttp = lokiHttp;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public void push(long tenantId, List<LogStream> streams) {
        if (streams.isEmpty()) {
            return;
        }
        // ⚠️ 空行集也要在上层过滤（这里再兜一次：Loki 不接受空 values 数组的流）
        List<LogStream> nonEmpty = streams.stream().filter(s -> !s.lines().isEmpty()).toList();
        if (nonEmpty.isEmpty()) {
            return;
        }
        byte[] body = gzip(jsonMapper.writeValueAsBytes(toPayload(nonEmpty)));
        NexoraException lastFailure = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                HttpResponse<String> response = lokiHttp.post(
                        "/loki/api/v1/push", String.valueOf(tenantId), body, true,
                        "application/json");
                if (response.statusCode() >= 200 && response.statusCode() < 300) {
                    return;
                }
                // ⚠️ 401（无/错 org）不重试：重试也不会好（配置错误 —— 对齐 BLOCKED 的判据）。
                if (response.statusCode() == 401) {
                    throw new NexoraException(
                            ErrorCode.INTERNAL_ERROR,
                            "Loki 拒绝了租户标识（X-Scope-OrgID=" + tenantId + "）："
                                    + response.body());
                }
                lastFailure = new NexoraException(
                        ErrorCode.INTERNAL_ERROR,
                        "Loki 推送失败（HTTP " + response.statusCode() + "）："
                                + abbreviate(response.body()));
                log.warn("M13 推送失败（第 {} 次，HTTP {}）：{}",
                        attempt, response.statusCode(), abbreviate(response.body()));
            } catch (IOException | InterruptedException ex) {
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                lastFailure = new NexoraException(
                        ErrorCode.INTERNAL_ERROR, "Loki 不可达：" + ex.getMessage(), ex);
                log.warn("M13 推送失败（第 {} 次，传输异常）：{}", attempt, ex.getMessage());
            }
            sleepQuietly(BACKOFF_MILLIS * attempt);
        }
        throw lastFailure == null
                ? new NexoraException(ErrorCode.INTERNAL_ERROR, "Loki 推送失败")
                : lastFailure;
    }

    /**
     * 组装 push JSON（{@code {"streams":[{"stream":{...},"values":[["<ns>","<line>"],…]}]}}）。
     *
     * @param streams 非空流
     * @return 请求体（未压缩）
     */
    private JsonNode toPayload(List<LogStream> streams) {
        ObjectNode root = jsonMapper.createObjectNode();
        ArrayNode streamsNode = root.putArray("streams");
        for (LogStream stream : streams) {
            ObjectNode node = streamsNode.addObject();
            ObjectNode labelsNode = node.putObject("stream");
            for (Map.Entry<String, String> label : stream.labels().entrySet()) {
                labelsNode.put(label.getKey(), label.getValue());
            }
            ArrayNode values = node.putArray("values");
            for (LogLine line : stream.lines()) {
                ArrayNode pair = values.addArray();
                // ⚠️ 纳秒字符串（数字会 400 —— E1 实测）。
                pair.add(nanoseconds(line.timestamp()));
                pair.add(line.line());
            }
        }
        return root;
    }

    /**
     * {@code Instant} → 纳秒 epoch 字符串。
     *
     * @param instant 时刻
     * @return 纳秒字符串
     */
    static String nanoseconds(java.time.Instant instant) {
        return String.valueOf(instant.getEpochSecond() * 1_000_000_000L + instant.getNano());
    }

    /**
     * gzip 压缩。
     *
     * @param raw 原文
     * @return 压缩体
     */
    private static byte[] gzip(byte[] raw) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(raw.length / 2);
        try (GZIPOutputStream gzip = new GZIPOutputStream(out)) {
            gzip.write(raw);
        } catch (IOException ex) {
            // ⚠️ 内存中的 gzip 不该失败；抛 Runtime 是刻意的（这是 bug 而不是环境问题）。
            throw new IllegalStateException("gzip 压缩失败", ex);
        }
        return out.toByteArray();
    }

    /**
     * 截断响应体（日志里不塞大段 JSON）。
     *
     * @param body 响应体
     * @return 截断后的文本
     */
    private static String abbreviate(String body) {
        if (body == null) {
            return "";
        }
        return body.length() <= 200 ? body : body.substring(0, 200) + "…";
    }

    /**
     * 退避等待（中断时恢复标志并提前结束等待）。
     *
     * @param millis 毫秒
     */
    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
