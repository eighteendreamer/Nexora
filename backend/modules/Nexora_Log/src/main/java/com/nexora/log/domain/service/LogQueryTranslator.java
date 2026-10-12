package com.nexora.log.domain.service;

import com.nexora.log.domain.model.ConditionKind;
import com.nexora.log.domain.model.LogQuery;
import com.nexora.log.domain.model.LogRule;
import java.util.ArrayList;
import java.util.List;

/**
 * 查询翻译（{@code 01} D106）—— <strong>纯函数</strong>：
 * 平台参数 → LogQL 表达式字符串（适配器负责拼 HTTP 请求）。
 *
 * <h2>⚠️⚠️ 三条红线（{@code 01} D106）</h2>
 * <ol>
 *   <li><strong>前端永远传不了 LogQL</strong> —— 本类只翻译 <u>平台参数</u>，
 *       没有任何「透传表达式」的入口；</li>
 *   <li><strong>区间有上限</strong> —— 在 {@code QueryWindow} 的构造器（不在翻译层）；</li>
 *   <li><strong>标签只用白名单</strong>（{@link LabelPolicy}）—— 没有第四个标签的入口。</li>
 * </ol>
 *
 * <h2>⚠️ 转义规则</h2>
 * <p>关键字进的是 LogQL 的<strong>双引号字符串</strong>：转义 {@code \}、{@code "}
 * 与控制字符（{@code \n} / {@code \r} / {@code \t} → 转义序列）。
 * ⚠️ <strong>大小写不敏感时不转义 {@code (?i)} 前缀本身</strong>：先转义关键词，再加前缀。
 *
 * <h2>⚠️ 选择器的兜底</h2>
 * <p>Loki 要求选择器<strong>至少含一个非空匹配</strong>。当平台参数里
 * 既没有 {@code serverId} 也没有 {@code sourceId} 时，用
 * {@code kind=~"SYSTEMD|FILE|DOCKER"} 兜底（对**本平台写入的数据**是恒真的 ——
 * 三个 kind 恰好是全部；且它仍是白名单标签）。
 */
public final class LogQueryTranslator {

    private LogQueryTranslator() {
    }

    /**
     * 把检索参数翻译成 LogQL 表达式（选择器 + 行过滤）。
     *
     * @param query 参数
     * @return LogQL 表达式（如 {@code {source_id="7"} |= "(?i)timeout"}）
     */
    public static String searchExpression(LogQuery query) {
        List<String> matchers = new ArrayList<>(2);
        if (query.serverId() != null) {
            matchers.add(LabelPolicy.LABEL_SERVER_ID + "=\"" + query.serverId() + "\"");
        }
        if (query.sourceId() != null) {
            matchers.add(LabelPolicy.LABEL_SOURCE_ID + "=\"" + query.sourceId() + "\"");
        }
        if (matchers.isEmpty()) {
            matchers.add(LabelPolicy.LABEL_KIND + "=~\"SYSTEMD|FILE|DOCKER\"");
        }
        StringBuilder expression = new StringBuilder("{").append(String.join(", ", matchers))
                .append("}");
        String keyword = query.keyword() == null ? "" : query.keyword();
        if (!keyword.isBlank()) {
            String escaped = escapeLogQlString(keyword);
            if (!query.caseSensitive()) {
                escaped = "(?i)" + escaped;
            }
            expression.append(query.regex() ? " |~ \"" : " |= \"").append(escaped).append('"');
        }
        return expression.toString();
    }

    /**
     * 规则的「窗口内命中数」表达式（{@code count_over_time}）—— 评估轮用。
     *
     * <p>⚠️ {@code KEYWORD} 加 {@code (?i)}（与检索页默认一致，见 {@code LogRule} 的类注释）；
     * {@code REGEX} 不加（用户自控）；{@code VOLUME} 即窗口内的总条数。
     *
     * <p>⚠️ 单源（v1 规则盯一个源）—— 选择器就是 {@code {source_id="X"}}。
     *
     * @param rule 规则
     * @return LogQL 聚合表达式（如 {@code count_over_time({source_id="7"} |= "(?i)oom"[300s])}）
     */
    public static String ruleCountExpression(LogRule rule) {
        StringBuilder expression = new StringBuilder();
        expression.append('{').append(LabelPolicy.LABEL_SOURCE_ID)
                .append("=\"").append(rule.sourceId()).append("\"}");
        if (rule.conditionKind() == ConditionKind.KEYWORD) {
            expression.append(" |= \"(?i)").append(escapeLogQlString(rule.pattern())).append('"');
        } else if (rule.conditionKind() == ConditionKind.REGEX) {
            expression.append(" |~ \"").append(escapeLogQlString(rule.pattern())).append('"');
        }
        return "count_over_time(" + expression + "[" + rule.windowSeconds() + "s])";
    }

    /**
     * 转义 LogQL 双引号字符串里的特殊字符。
     *
     * @param value 原值
     * @return 可放进 {@code "…"} 的转义串
     */
    static String escapeLogQlString(String value) {
        StringBuilder escaped = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '\\' -> escaped.append("\\\\");
                case '"' -> escaped.append("\\\"");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\t' -> escaped.append("\\t");
                default -> escaped.append(ch);
            }
        }
        return escaped.toString();
    }
}
