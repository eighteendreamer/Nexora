package com.nexora.log.adapter.output.loki;

import com.nexora.log.domain.model.LogLine;
import com.nexora.log.domain.model.LogPage;
import com.nexora.log.domain.model.LogQuery;
import com.nexora.log.domain.model.SearchDirection;
import com.nexora.log.domain.port.LogSearchPort;
import com.nexora.log.domain.service.LogQueryTranslator;
import com.nexora.log.domain.service.SearchCursorCodec;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Loki 检索适配器（{@code GET /loki/api/v1/query_range}）。
 *
 * <h2>⚠️ 分页语义（{@code 04} §3.1 与 {@code SearchCursorCodec}）</h2>
 * <ul>
 *   <li>请求 {@code limit + 1 + skip} 条（多取用于 hasMore 探测 + 跳过的补偿）；</li>
 *   <li>多流结果<strong>归并排序</strong>（{@code BACKWARD} 新→旧 / {@code FORWARD} 旧→新）——
 *       ⚠️ 前端与服务端都不再重排（本层排一次就够）；</li>
 *   <li>边界行按 {@code boundarySkip} <strong>跳过前 k 条同纳秒行</strong>
 *       （翻页的「同纳秒不丢」——字节不同的兄弟行保留）；</li>
 *   <li>{@code nextFrom} = 本页最后一行的 ts + {@code |k}<sub>本页同纳秒尾行数</sub>。</li>
 * </ul>
 *
 * <h2>⚠️ 降级：不可达 / 非 2xx → {@code degraded=true} + 空页</h2>
 * <p>「日志存储挂了」是<strong>世界的状态</strong>（{@code 04} §4.1）——
 * 报 4xx/5xx 会让页面把「存储挂了」与「查询写错了」混起来。
 */
@Component("lokiSearchAdapter")
public class LokiSearchAdapter implements LogSearchPort {

    private static final Logger log = LoggerFactory.getLogger(LokiSearchAdapter.class);

    private final LokiHttp lokiHttp;
    private final JsonMapper jsonMapper;

    /**
     * 构造。
     *
     * @param lokiHttp   Loki 客户端
     * @param jsonMapper JSON 解析器
     */
    public LokiSearchAdapter(LokiHttp lokiHttp, JsonMapper jsonMapper) {
        this.lokiHttp = lokiHttp;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public SearchOutcome search(long tenantId, LogQuery query) {
        try {
            Map<String, String> params = new HashMap<>();
            params.put("query", LogQueryTranslator.searchExpression(query));
            params.put("start", LokiPushAdapter.nanoseconds(query.window().from()));
            // ⚠️⚠️ end 要用 **+1ns** 补偿 Loki 的【排他】语义
            // （2026-10-13 实测：{@code end=t} 不含 ts==t 的行，{@code end=t+1ns} 才含）——
            // 平台对外的契约是「区间含两端」；不补偿会让「翻页游标那一纳秒」的行
            // 在下一页**整组消失**（|k 机制也就无从谈起）。
            params.put("end", LokiPushAdapter.nanoseconds(query.window().to().plusNanos(1)));
            params.put("limit", String.valueOf(query.limit() + 1 + query.boundarySkip()));
            params.put("direction", query.direction() == SearchDirection.BACKWARD
                    ? "backward" : "forward");
            HttpResponse<String> response = lokiHttp.get(
                    "/loki/api/v1/query_range", String.valueOf(tenantId), params);
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("M13 检索降级：Loki 返回 HTTP {}：{}",
                        response.statusCode(), abbreviate(response.body()));
                return new SearchOutcome(new LogPage(List.of(), false, null), true);
            }
            return new SearchOutcome(trancateToPage(query, parseLines(response.body())), false);
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("M13 检索降级：Loki 不可达（{}）", ex.getMessage());
            return new SearchOutcome(new LogPage(List.of(), false, null), true);
        }
    }

    /**
     * 解析 {@code query_range} 响应为行清单（多流归并排序在 {@link #trancateToPage} 里做）。
     *
     * @param body 响应体
     * @return 行（未排序）
     */
    private List<LogLine> parseLines(String body) {
        JsonNode root = jsonMapper.readTree(body);
        JsonNode result = root.path("data").path("result");
        List<LogLine> lines = new ArrayList<>();
        if (!result.isArray()) {
            return lines;
        }
        for (JsonNode stream : result) {
            long sourceId = asLong(stream.path("stream").path("source_id").asString());
            for (JsonNode pair : stream.path("values")) {
                String nano = pair.path(0).asString();
                String content = pair.path(1).asString();
                lines.add(new LogLine(parseNano(nano), content, sourceId));
            }
        }
        return lines;
    }

    /**
     * 排序 → 边界跳过 → 截页 → 生成游标。
     *
     * @param query 查询
     * @param lines 全部行（未排序）
     * @return 页
     */
    private static LogPage trancateToPage(LogQuery query, List<LogLine> lines) {
        Comparator<LogLine> byTimestamp = Comparator.comparing(LogLine::timestamp);
        lines.sort(query.direction() == SearchDirection.BACKWARD
                ? byTimestamp.reversed() : byTimestamp);

        // ⚠️ 边界跳过：方向决定哪一端是「游标端」（BACKWARD 是 to，FORWARD 是 from）。
        Instant edge = query.direction() == SearchDirection.BACKWARD
                ? query.window().to() : query.window().from();
        List<LogLine> eligible = new ArrayList<>(lines.size());
        int toSkip = query.boundarySkip();
        for (LogLine line : lines) {
            if (toSkip > 0 && line.timestamp().equals(edge)) {
                toSkip--;
                continue;
            }
            eligible.add(line);
        }

        boolean hasMore = eligible.size() > query.limit();
        List<LogLine> page = hasMore ? eligible.subList(0, query.limit()) : eligible;
        String nextFrom = null;
        if (!page.isEmpty()) {
            Instant boundary = page.get(page.size() - 1).timestamp();
            int sameNs = 0;
            for (int i = page.size() - 1; i >= 0; i--) {
                if (page.get(i).timestamp().equals(boundary)) {
                    sameNs++;
                } else {
                    break;
                }
            }
            nextFrom = SearchCursorCodec.encode(boundary, sameNs);
        }
        return new LogPage(List.copyOf(page), hasMore, nextFrom);
    }

    /**
     * 纳秒字符串 → {@link Instant}。
     *
     * @param nano 纳秒 epoch 字符串
     * @return 时刻
     */
    private static Instant parseNano(String nano) {
        long total = Long.parseLong(nano);
        return Instant.ofEpochSecond(Math.floorDiv(total, 1_000_000_000L),
                Math.floorMod(total, 1_000_000_000L));
    }

    /**
     * 安全转 long（解析不了给 0 —— 只会发生在标签缺失时）。
     *
     * @param value 字符串
     * @return 数值
     */
    private static long asLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            return 0L;
        }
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
}
