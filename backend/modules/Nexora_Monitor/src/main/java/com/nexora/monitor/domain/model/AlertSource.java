package com.nexora.monitor.domain.model;

/**
 * 告警规则的<strong>触发来源</strong>（{@code 02-domain-model.md} §4.1）。
 *
 * <h2>⚠️⚠️ 它决定了「这条规则在判什么」，且字段必须<u>恰好</u>匹配</h2>
 * <table border="1">
 *   <caption>来源与字段的对应</caption>
 *   <tr><th>取值</th><th>必须有的字段</th><th>必须<strong>没有</strong>的字段</th></tr>
 *   <tr><td>{@link #METRIC}</td>
 *       <td>{@code metricKind} / {@code comparator} / {@code threshold}</td>
 *       <td>{@code probeId}</td></tr>
 *   <tr><td>{@link #PROBE}</td>
 *       <td>{@code probeId}</td>
 *       <td>{@code metricKind} / {@code comparator} / {@code threshold}</td></tr>
 * </table>
 *
 * <p>⚠️ <strong>两者都填或都不填，会让「这条规则到底在判什么」<u>没有唯一答案</u></strong> ——
 * 而它<strong>不报错</strong>，只表现为「告警有时响有时不响」。
 * 库层的 {@code ck_rule_source_fields} 与 {@link AlertRule} 的构造器<strong>各守一道</strong>。
 */
public enum AlertSource {

    /** 指标阈值（例如「CPU 使用率 &gt; 90」）。 */
    METRIC,

    /** 探测失败（例如「这个 URL 连续 3 次探不通」）。 */
    PROBE
}
