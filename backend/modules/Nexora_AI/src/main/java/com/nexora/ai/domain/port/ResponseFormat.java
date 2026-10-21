package com.nexora.ai.domain.port;

/**
 * 结构化输出的要求（`01` D2204 的<b>三种档位</b>）。
 *
 * <h2>⚠️ 这三档不是「三种实现」，而是「三句话的承诺强度」</h2>
 * <table border="1">
 *   <caption>承诺强度</caption>
 *   <tr><th>档</th><th>provider 承诺</th><th>我们要不要校验</th></tr>
 *   <tr><td>{@link #JSON_SCHEMA}</td><td>输出符合给定 schema</td><td><b>要</b>（版本/模型差异）</td></tr>
 *   <tr><td>{@link #JSON_OBJECT}</td><td>输出是<b>合法 JSON</b>（不保证字段）</td><td><b>要</b>（必须）</td></tr>
 *   <tr><td>{@link #NONE}</td><td>无承诺（纯文本）</td><td>不适用（本模块不解析）</td></tr>
 * </table>
 *
 * ⚠️ 本模块**所有**结构化用途（分析 / SQL / 报表草稿）都用 {@code JSON_SCHEMA} 或
 * {@code JSON_OBJECT}，**没有** {@code NONE} 的调用点 —— 保留 {@code NONE} 是为了
 * 「将来做纯文本摘要」时有明确的表达方式，而不是让人偷偷用 JSON 档位去拿纯文本。
 */
public enum ResponseFormat {

    /** 强约束：请求带 {@code json_schema} + {@code strict: true}。 */
    JSON_SCHEMA,

    /** 弱约束：只要求是合法 JSON（⚠️ prompt 里必须出现 "JSON" 字样，见 D2204）。 */
    JSON_OBJECT,

    /** 不要求结构（纯文本）。 */
    NONE
}
