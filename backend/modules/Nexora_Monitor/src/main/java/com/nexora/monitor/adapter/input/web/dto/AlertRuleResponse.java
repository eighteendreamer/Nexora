package com.nexora.monitor.adapter.input.web.dto;

import com.nexora.monitor.domain.model.AlertRule;
import java.math.BigDecimal;
import java.util.List;

/**
 * 告警规则的响应（{@code 04-api-contract} §2.5 端点 13 / 14）。
 *
 * <h2>⚠️ 条件字段<u>按来源</u>回显：不适用的一律 {@code null}</h2>
 * <p>{@code METRIC} 规则没有 {@code probeId}，{@code PROBE} 规则没有
 * {@code metricKind}/{@code comparator}/{@code threshold} ——
 * ⚠️ 回显时<strong>不要补默认值</strong>（例如给 {@code PROBE} 规则补一个
 * {@code threshold: 0}），那会让「不适用」与「阈值是 0」<strong>不可区分</strong>。
 *
 * @param id                  标识
 * @param name                规则名
 * @param source              触发来源
 * @param metricKind          指标（仅 {@code METRIC}），否则 {@code null}
 * @param comparator          比较符（仅 {@code METRIC}），否则 {@code null}
 * @param threshold           阈值（仅 {@code METRIC}），否则 {@code null}
 * @param probeId             探测项（仅 {@code PROBE}），否则 {@code null}
 * @param serverId            指定生效服务器（仅 {@code METRIC} 可选；{@code null} = 全部服务器）
 * @param runbookUrl          应急处置手册链接，可为 {@code null}
 * @param consecutiveBreaches 连续 N 次满足才触发
 * @param severity            级别
 * @param silenceMinutes      沉默期（分钟）
 * @param channels            通知渠道
 * @param enabled             是否启用
 * @param version             乐观锁版本
 */
public record AlertRuleResponse(
        long id,
        String name,
        String source,
        String metricKind,
        String comparator,
        BigDecimal threshold,
        Long probeId,
        Long serverId,
        String runbookUrl,
        int consecutiveBreaches,
        String severity,
        int silenceMinutes,
        List<String> channels,
        boolean enabled,
        long version) {

    /**
     * 由领域对象转换。
     *
     * @param rule 规则
     * @return 响应
     */
    public static AlertRuleResponse from(AlertRule rule) {
        return new AlertRuleResponse(
                rule.id(),
                rule.name(),
                rule.source().name(),
                rule.metricKind() == null ? null : rule.metricKind().name(),
                rule.comparator() == null ? null : rule.comparator().name(),
                rule.threshold(),
                rule.probeId(),
                rule.serverId(),
                rule.runbookUrl(),
                rule.consecutiveBreaches(),
                rule.severity().name(),
                rule.silenceMinutes(),
                rule.channels(),
                rule.enabled(),
                rule.version());
    }
}
