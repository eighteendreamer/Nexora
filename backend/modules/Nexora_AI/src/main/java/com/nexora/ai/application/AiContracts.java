package com.nexora.ai.application;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.ai.domain.model.AnalysisFinding;
import com.nexora.ai.domain.model.DraftAggregation;
import com.nexora.ai.domain.model.DraftChartType;
import com.nexora.ai.domain.model.DraftMetric;
import com.nexora.ai.domain.model.FindingKind;
import com.nexora.ai.domain.model.ReportDraft;
import com.nexora.ai.domain.port.ChatMessage;
import com.nexora.ai.domain.port.ChatRequest;
import com.nexora.ai.domain.port.ChatRole;
import com.nexora.ai.domain.service.JsonContract;
import com.nexora.core.common.exception.NexoraException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * 与模型的<b>契约</b>：三种用途的 prompt / JSON Schema / 输出解析，各一处。
 *
 * <h2>⚠️ 为什么把三样放在同一个类里</h2>
 * <p>「schema 说要 {@code summary}、prompt 说叫 {@code conclusion}、解析读 {@code summary}」
 * —— 这三者**必须一起改**。分成三个文件时，改一处忘另两处的结果是
 * 「模型返回得好好的，解析永远失败」（而且报的是 {@code AI_OUTPUT_INVALID}，看起来像模型的问题）。
 *
 * <h2>⚠️ prompt 里必须出现 "JSON" 这个词</h2>
 * <p>DeepSeek 等 provider 在 {@code response_format=json_object} 时**硬性要求**
 * prompt 里出现 "json"（大小写不敏感），否则直接 400。
 * → 三个 system prompt 的末尾都带一句含 "JSON" 的说明（`08` §三 的实测结论）。
 */
@Component("aiContracts")
public class AiContracts {

    /** 分析结论的 JSON Schema。 */
    private static final String OPS_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "summary": { "type": "string" },
                "findings": {
                  "type": "array",
                  "items": {
                    "type": "object",
                    "properties": {
                      "kind": {
                        "type": "string",
                        "enum": ["ANOMALY","ROOT_CAUSE","RECOMMENDATION","RISK","SUGGESTED_ACTION"]
                      },
                      "summary": { "type": "string" }
                    },
                    "required": ["kind", "summary"],
                    "additionalProperties": false
                  }
                }
              },
              "required": ["summary", "findings"],
              "additionalProperties": false
            }
            """;

    /** SQL 提案的 JSON Schema。 */
    private static final String SQL_SCHEMA = """
            {
              "type": "object",
              "properties": { "sql": { "type": "string" } },
              "required": ["sql"],
              "additionalProperties": false
            }
            """;

    /** 报表草稿的 JSON Schema。 */
    private static final String REPORT_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "datasetName": { "type": "string" },
                "sql": { "type": "string" },
                "dimensions": { "type": "array", "items": { "type": "string" } },
                "metrics": {
                  "type": "array",
                  "items": {
                    "type": "object",
                    "properties": {
                      "column": { "type": "string" },
                      "aggregation": {
                        "type": "string",
                        "enum": ["SUM","AVG","COUNT","MIN","MAX"]
                      },
                      "label": { "type": "string" }
                    },
                    "required": ["column", "aggregation", "label"],
                    "additionalProperties": false
                  }
                },
                "chartType": {
                  "type": "string",
                  "enum": ["TABLE","LINE","BAR","AREA","PIE","FUNNEL","KPI","RANKING"]
                }
              },
              "required": ["datasetName","sql","dimensions","metrics","chartType"],
              "additionalProperties": false
            }
            """;

    /**
     * 分析的 system prompt。
     *
     * <p>⚠️ 明确写「不要编造数据」：模型在没有证据时会**乐于编**，
     * 而运维结论被当成事实去执行的代价很高（`01` D2203：结论不会自动执行，但人会看）。
     *
     * @return 文本
     */
    public String opsSystemPrompt() {
        return """
                你是运维分析助手。只根据用户提供的上下文做判断；上下文里没有的信息不要编造。
                如果证据不足，就在 summary 里直接说明「证据不足」，不要给出确定的根因。
                输出必须是 JSON 对象，字段：summary（字符串）、findings（数组，
                每项含 kind 与 summary；kind 只能是 ANOMALY / ROOT_CAUSE / RECOMMENDATION /
                RISK / SUGGESTED_ACTION 之一）。
                """;
    }

    /**
     * 分析的 schema。
     *
     * @return JSON Schema 文本
     */
    public String opsSchema() {
        return OPS_SCHEMA;
    }

    /**
     * 构造分析的消息。
     *
     * @param subject 主题
     * @param context 上下文（已过预算校验）
     * @return 消息
     */
    public List<ChatMessage> opsMessages(String subject, String context) {
        return List.of(
                ChatMessage.of(ChatRole.SYSTEM, opsSystemPrompt()),
                ChatMessage.of(ChatRole.USER, "分析主题：" + subject + "\n\n上下文：\n" + context));
    }

    /**
     * 解析分析输出。
     *
     * @param content 模型输出
     * @return 载荷
     * @throws NexoraException 输出不合契约（502）
     */
    public OpsPayload parseOps(String content) {
        JsonNode root = JsonContract.parseObject(content);
        String summary = JsonContract.requireText(root, "summary", 4000);
        JsonNode findingsNode = JsonContract.requireArray(root, "findings", 1, 20);
        List<AnalysisFinding> findings = new ArrayList<>();
        for (JsonNode item : findingsNode) {
            FindingKind kind = JsonContract.requireEnum(item, "kind", FindingKind.class);
            String text = JsonContract.requireText(
                    item, "summary", AnalysisFinding.MAX_SUMMARY_LENGTH);
            findings.add(new AnalysisFinding(kind, text));
        }
        return new OpsPayload(summary, findings);
    }

    /**
     * 分析输出的载荷（⚠️ 不含 {@code invocationId} —— 它由调用记录决定，
     * 而解析发生在「记录还没写」的时候；让聚合在拿到 id 之后再创建一次，避免占位 0L）。
     *
     * @param summary  摘要
     * @param findings 结论
     */
    public record OpsPayload(String summary, List<AnalysisFinding> findings) {
    }

    /**
     * SQL 的 system prompt。
     *
     * @return 文本
     */
    public String sqlSystemPrompt() {
        return """
                你是 SQL 生成助手。根据用户的自然语言与给定的表结构，写一条**只读** SQL
                （只能 SELECT / WITH / EXPLAIN；禁止任何写操作、禁止多条语句、禁止 DDL）。
                表名与列名只能来自用户给出的表结构，不要臆造。
                输出必须是 JSON 对象，字段：sql（字符串）。
                """;
    }

    /**
     * SQL 的 schema。
     *
     * @return JSON Schema 文本
     */
    public String sqlSchema() {
        return SQL_SCHEMA;
    }

    /**
     * 构造 SQL 的消息。
     *
     * @param naturalLanguage 自然语言
     * @param schemaText      表结构（可空）
     * @return 消息
     */
    public List<ChatMessage> sqlMessages(String naturalLanguage, String schemaText) {
        String schema = schemaText == null || schemaText.isBlank()
                ? "（未提供表结构 —— 只用 SELECT 常量表达式，不要引用任何表）"
                : schemaText;
        return List.of(
                ChatMessage.of(ChatRole.SYSTEM, sqlSystemPrompt()),
                ChatMessage.of(ChatRole.USER,
                        "表结构：\n" + schema + "\n\n需求：" + naturalLanguage));
    }

    /**
     * 解析 SQL 输出。
     *
     * @param content 模型输出
     * @return SQL 文本
     * @throws NexoraException 输出不合契约
     */
    public String parseSql(String content) {
        JsonNode root = JsonContract.parseObject(content);
        return JsonContract.requireText(root, "sql", 20_000);
    }

    /**
     * 报表的 system prompt。
     *
     * @return 文本
     */
    public String reportSystemPrompt() {
        return """
                你是报表配置助手。根据用户的自然语言与表结构，给出数据集名、只读 SQL、
                维度（1–5 个列名）、度量（1–5 个，含 column / aggregation / label；
                aggregation 只能是 SUM / AVG / COUNT / MIN / MAX）、以及图表类型
                （TABLE / LINE / BAR / AREA / PIE / FUNNEL / KPI / RANKING 之一）。
                SQL 必须只读（只能 SELECT / WITH / EXPLAIN，禁止写操作与多条语句）。
                输出必须是 JSON 对象。
                """;
    }

    /**
     * 报表的 schema。
     *
     * @return JSON Schema 文本
     */
    public String reportSchema() {
        return REPORT_SCHEMA;
    }

    /**
     * 构造报表草稿的消息。
     *
     * @param naturalLanguage 自然语言
     * @param schemaText      表结构
     * @return 消息
     */
    public List<ChatMessage> reportMessages(String naturalLanguage, String schemaText) {
        String schema = schemaText == null || schemaText.isBlank()
                ? "（未提供表结构）"
                : schemaText;
        return List.of(
                ChatMessage.of(ChatRole.SYSTEM, reportSystemPrompt()),
                ChatMessage.of(ChatRole.USER,
                        "表结构：\n" + schema + "\n\n需求：" + naturalLanguage));
    }

    /**
     * 解析报表草稿输出。
     *
     * @param content 模型输出
     * @return 草稿
     * @throws NexoraException 输出不合契约
     */
    public ReportDraft parseReport(String content) {
        JsonNode root = JsonContract.parseObject(content);
        String name = JsonContract.requireText(root, "datasetName", ReportDraft.MAX_NAME_LENGTH);
        String sql = JsonContract.requireText(root, "sql", 20_000);
        JsonNode dimensionsNode = JsonContract.requireArray(
                root, "dimensions", 1, ReportDraft.MAX_ITEMS);
        List<String> dimensions = new ArrayList<>();
        for (JsonNode item : dimensionsNode) {
            dimensions.add(item.asString());
        }
        JsonNode metricsNode = JsonContract.requireArray(root, "metrics", 1, ReportDraft.MAX_ITEMS);
        List<DraftMetric> metrics = new ArrayList<>();
        for (JsonNode item : metricsNode) {
            String column = JsonContract.requireText(item, "column", DraftMetric.MAX_TEXT_LENGTH);
            DraftAggregation aggregation = JsonContract.requireEnum(
                    item, "aggregation", DraftAggregation.class);
            String label = JsonContract.requireText(item, "label", DraftMetric.MAX_TEXT_LENGTH);
            metrics.add(new DraftMetric(column, aggregation, label));
        }
        DraftChartType chartType = JsonContract.requireEnum(
                root, "chartType", DraftChartType.class);
        return new ReportDraft(name, sql, dimensions, metrics, chartType);
    }

    /**
     * ⚠️ 按 provider 能力构造请求（D2204 的<b>唯一</b>决策点）。
     *
     * <p>{@code supportsJsonSchema=true} → {@code json_schema}（强约束）；
     * 否则 → {@code json_object}（弱约束，靠本地 {@code JsonContract} 兜底）。
     * ⚠️ 这个判断**只在这里**：三个服务各写一遍的话，迟早有一个用错档位，
     * 而错档位的现象是「模型返回格式变了」—— 看起来像模型的问题。
     *
     * @param provider  provider
     * @param messages  消息
     * @param schema    JSON Schema
     * @param maxTokens 输出上限
     * @return 请求
     */
    public ChatRequest requestFor(
            com.nexora.ai.domain.model.AiProvider provider,
            List<ChatMessage> messages,
            String schema,
            int maxTokens) {
        return provider.supportsJsonSchema()
                ? ChatRequest.jsonSchema(messages, maxTokens, schema)
                : ChatRequest.jsonObject(messages, maxTokens);
    }

    /**
     * ⚠️ 用途 → 审计动作的映射（**只有一处**）。
     *
     * <p>放在这里而不是散在各服务里：`06` §三 说「加第四个用途必须加一个审计动作」——
     * 集中映射让「漏了」变成**一处**可核对的事（`MEMORY.md` 1.8①）。
     *
     * @param purpose 用途名
     * @return 审计动作
     */
    public String auditActionOf(String purpose) {
        return switch (purpose) {
            case "OPS_ANALYSIS" -> AiWriteSupport.ACTION_INVOKE_OPS;
            case "SQL_GENERATION" -> AiWriteSupport.ACTION_INVOKE_SQL;
            case "REPORT_DRAFT" -> AiWriteSupport.ACTION_INVOKE_REPORT;
            default -> throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID, "未知用途：" + purpose);
        };
    }
}
