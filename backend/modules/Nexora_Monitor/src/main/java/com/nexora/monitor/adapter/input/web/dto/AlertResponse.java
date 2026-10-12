package com.nexora.monitor.adapter.input.web.dto;

import com.nexora.monitor.domain.model.Alert;
import com.nexora.monitor.domain.model.AlertRule;
import java.time.Instant;

/**
 * 告警的响应（{@code 04-api-contract} §2.4 端点 10 / 11 / 12）。
 *
 * <h2>⚠️ 时间线字段原样回显 —— 它们是「这条告警发生了什么」的唯一证据</h2>
 * <p>⚠️ 尤其 {@code startedAt} / {@code resolvedAt}：<strong>恢复通知里的「持续了多久」
 * 就是从这两个算的</strong>（{@code 02} §5.3）。
 *
 * <h2>⚠️ {@code ruleName} / {@code severity} 来自<u>规则</u></h2>
 * <p>它们<strong>可能为 {@code null}</strong> —— 规则被停用或删除后，
 * 历史告警仍会指向它。⚠️ 调用方要显示「规则已不存在」，而<strong>不是</strong>崩溃。
 *
 * @param id                  标识
 * @param ruleId              规则标识
 * @param ruleName            规则名，可为 {@code null}
 * @param severity            级别，可为 {@code null}
 * @param subjectKey          告警对象（{@code "server:12"} / {@code "probe:34"}）
 * @param state               状态
 * @param consecutiveBreaches ⚠️ <strong>已连续不满足的次数</strong>（持久证据）
 * @param firstBreachAt       首次不满足时刻，可为 {@code null}
 * @param startedAt           触发时刻，可为 {@code null}
 * @param resolvedAt          恢复时刻，可为 {@code null}
 * @param silencedUntil       沉默期截止，可为 {@code null}
 * @param notifiedAt          上次成功通知时刻，可为 {@code null}
 * @param acknowledgedAt      确认时刻，可为 {@code null}
 * @param acknowledgedBy      确认人，可为 {@code null}
 * @param version             乐观锁版本
 */
public record AlertResponse(
        long id,
        long ruleId,
        String ruleName,
        String severity,
        String subjectKey,
        String state,
        int consecutiveBreaches,
        Instant firstBreachAt,
        Instant startedAt,
        Instant resolvedAt,
        Instant silencedUntil,
        Instant notifiedAt,
        Instant acknowledgedAt,
        String acknowledgedBy,
        long version) {

    /**
     * 由领域对象转换。
     *
     * @param alert 告警
     * @param rule  规则，<strong>可为 {@code null}</strong>
     * @return 响应
     */
    public static AlertResponse from(Alert alert, AlertRule rule) {
        return new AlertResponse(
                alert.id(),
                alert.ruleId(),
                rule == null ? null : rule.name(),
                rule == null ? null : rule.severity().name(),
                alert.subjectKey(),
                alert.state().name(),
                alert.consecutiveBreaches(),
                alert.firstBreachAt(),
                alert.startedAt(),
                alert.resolvedAt(),
                alert.silencedUntil(),
                alert.notifiedAt(),
                alert.acknowledgedAt(),
                alert.acknowledgedBy(),
                alert.version());
    }
}
