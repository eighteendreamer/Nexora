package com.nexora.ai.adapter.output.persistence;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.ai.domain.model.AnalysisFinding;
import com.nexora.ai.domain.model.FindingKind;
import com.nexora.core.common.exception.NexoraException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * 分析结论 ↔ jsonb 文本（**本模块唯一**的 jsonb 转换实现）。
 *
 * <h2>⚠️ 为什么手写映射而不是 {@code writeValueAsString(List<AnalysisFinding>)}</h2>
 * <p>自动映射会依赖 record 的分量名与枚举的 {@code name()} ——
 * 两者一旦改名（比如有人给 {@code summary} 加个 {@code @JsonProperty}），
 * **库里的历史数据就静默读不出来了**（表现为「结论列表变空」而不是报错）。
 * 手写映射让「键名」只有一处定义，改名时**必须**改这里。
 *
 * <h2>⚠️ 读不出来时怎么办</h2>
 * <p>历史行的形状不对 → 抛 {@code AI_OUTPUT_INVALID}（不是静默跳过）：
 * 静默跳过会让「一条结论凭空消失」，而那正是最需要被发现的故障。
 */
@Component("aiJson")
public class AiJson {

    private final JsonMapper jsonMapper;

    /**
     * 构造。
     *
     * @param jsonMapper Jackson 映射器（Spring 提供）
     */
    public AiJson(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    /**
     * 结论列表 → jsonb 文本。
     *
     * @param findings 结论
     * @return JSON 数组文本
     */
    public String writeFindings(List<AnalysisFinding> findings) {
        ArrayNode array = jsonMapper.createArrayNode();
        for (AnalysisFinding finding : findings) {
            ObjectNode node = array.addObject();
            node.put("kind", finding.kind().name());
            node.put("summary", finding.summary());
        }
        return jsonMapper.writeValueAsString(array);
    }

    /**
     * jsonb 文本 → 结论列表。
     *
     * @param text JSON 数组文本
     * @return 结论
     * @throws NexoraException 形状不认识（历史数据损坏）
     */
    public List<AnalysisFinding> readFindings(String text) {
        if (text == null || text.isBlank()) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "分析结论的 jsonb 为空");
        }
        JsonNode root;
        try {
            root = jsonMapper.readTree(text);
        } catch (JacksonException malformed) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID, "分析结论的 jsonb 不是合法 JSON");
        }
        if (!root.isArray()) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "分析结论的 jsonb 不是数组");
        }
        List<AnalysisFinding> findings = new ArrayList<>();
        for (JsonNode item : root) {
            String kind = item.path("kind").asString();
            String summary = item.path("summary").asString();
            try {
                findings.add(new AnalysisFinding(FindingKind.valueOf(kind), summary));
            } catch (IllegalArgumentException unknown) {
                throw new NexoraException(
                        AiErrorCode.AI_OUTPUT_INVALID, "分析结论里的 kind 不认识：" + kind);
            }
        }
        return findings;
    }
}
