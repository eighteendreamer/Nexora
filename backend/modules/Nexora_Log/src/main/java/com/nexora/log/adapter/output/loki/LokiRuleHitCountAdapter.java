package com.nexora.log.adapter.output.loki;

import com.nexora.log.domain.model.LogRule;
import com.nexora.log.domain.port.RuleHitCountPort;
import com.nexora.log.domain.service.LogQueryTranslator;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 规则命中数适配器（{@code GET /loki/api/v1/query}，即时向量）。
 *
 * <h2>⚠️ 失败语义与检索<u>不同</u></h2>
 * <p>评估轮没有「降级」可言（不知道命中数就不能推进状态）→
 * 一切失败抛 {@link EvaluationQueryException}：评估服务对<strong>单条规则</strong>
 * 记 WARN + 跳过本轮，<strong>不连坐整轮</strong>
 * （⚠️ 典型失败源：<strong>RE2 与 Java 正则的语法差</strong> ——
 * lookaround / 反向引用在 Java 合法、在 Loki 非法；{@code LogRule} 已登记该边界）。
 */
@Component("lokiRuleHitCountAdapter")
public class LokiRuleHitCountAdapter implements RuleHitCountPort {

    private final LokiHttp lokiHttp;
    private final JsonMapper jsonMapper;

    /**
     * 构造。
     *
     * @param lokiHttp   Loki 客户端
     * @param jsonMapper JSON 解析器
     */
    public LokiRuleHitCountAdapter(LokiHttp lokiHttp, JsonMapper jsonMapper) {
        this.lokiHttp = lokiHttp;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public long countHits(long tenantId, LogRule rule, Instant now) {
        try {
            HttpResponse<String> response = lokiHttp.get(
                    "/loki/api/v1/query", String.valueOf(tenantId),
                    Map.of(
                            "query", LogQueryTranslator.ruleCountExpression(rule),
                            "time", LokiPushAdapter.nanoseconds(now)));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new EvaluationQueryException(
                        "Loki 返回 HTTP " + response.statusCode() + "：" + abbreviate(response.body()),
                        null);
            }
            return parseCount(response.body());
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new EvaluationQueryException("Loki 不可达：" + ex.getMessage(), ex);
        }
    }

    /**
     * 解析即时向量：{@code data.result[0].value[1]} = 数值字符串；空结果 = 0。
     *
     * @param body 响应体
     * @return 命中数（四舍五入到 long）
     * @throws EvaluationQueryException 响应形状不认识
     */
    private long parseCount(String body) {
        JsonNode result = jsonMapper.readTree(body).path("data").path("result");
        if (!result.isArray() || result.isEmpty()) {
            // 空向量 = 窗口内没有任何匹配 —— 是 0，不是错误。
            return 0L;
        }
        String value = result.path(0).path("value").path(1).asString();
        try {
            return Math.round(Double.parseDouble(value));
        } catch (NumberFormatException ex) {
            throw new EvaluationQueryException("Loki 返回值无法解析：" + value, ex);
        }
    }

    /**
     * 截断响应体。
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
