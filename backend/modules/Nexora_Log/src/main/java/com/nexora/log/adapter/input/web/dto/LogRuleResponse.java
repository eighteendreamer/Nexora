package com.nexora.log.adapter.input.web.dto;

import com.nexora.log.application.LogRuleCommandService;
import com.nexora.log.domain.model.LogAlert;
import com.nexora.log.domain.model.LogRule;
import java.time.Instant;
import java.util.List;

/**
 * 日志规则响应（{@code 04} §3.6 —— 每行<strong>联告警状态</strong>）。
 *
 * <h2>⚠️ 三联必须分得开</h2>
 * <p>{@code alert == null} = <strong>从未触发</strong>（{@code log_alert} 没有行）；
 * {@code state == "FIRING"} = 正在响；{@code state == "RESOLVED"} = 已恢复（{@code resolvedAt} 非空）。
 *
 * @param id             标识
 * @param name           规则名
 * @param sourceId       盯的源
 * @param sourceName     源名（服务端补齐；可空）
 * @param conditionKind  条件类型
 * @param pattern        匹配模式（VOLUME 时为 {@code null}）
 * @param windowSeconds  回看窗口（秒）
 * @param threshold      阈值
 * @param severity       级别
 * @param silenceMinutes 冷却（分钟）
 * @param channels       渠道
 * @param enabled        启用态
 * @param version        乐观锁版本
 * @param alert          告警状态（**可空 = 从未触发**）
 */
public record LogRuleResponse(
        long id,
        String name,
        long sourceId,
        String sourceName,
        String conditionKind,
        String pattern,
        int windowSeconds,
        int threshold,
        String severity,
        int silenceMinutes,
        List<String> channels,
        boolean enabled,
        long version,
        AlertSummary alert) {

    /**
     * 告警摘要。
     *
     * @param state          状态（{@code FIRING} / {@code RESOLVED}）
     * @param firedAt        本次进入 FIRING 的时刻
     * @param resolvedAt     恢复时刻（FIRING 时可空）
     * @param hitCount       最近一次评估的命中数
     * @param lastNotifiedAt 上次成功通知的时刻（可空 = 还没投出去过）
     */
    public record AlertSummary(
            String state, Instant firedAt, Instant resolvedAt, int hitCount,
            Instant lastNotifiedAt) {

        /**
         * 由告警转换。
         *
         * @param alert 告警（可空）
         * @return 摘要（可空）
         */
        static AlertSummary from(LogAlert alert) {
            if (alert == null) {
                return null;
            }
            return new AlertSummary(
                    alert.state().name(), alert.firedAt(), alert.resolvedAt(), alert.hitCount(),
                    alert.lastNotifiedAt());
        }
    }

    /**
     * 由视图转换。
     *
     * @param view 服务层视图
     * @return 响应
     */
    public static LogRuleResponse from(LogRuleCommandService.RuleView view) {
        LogRule rule = view.rule();
        return new LogRuleResponse(
                rule.id(), rule.name(), rule.sourceId(), view.sourceName(),
                rule.conditionKind().name(), rule.pattern(), rule.windowSeconds(),
                rule.threshold(), rule.severity().name(), rule.silenceMinutes(), rule.channels(),
                rule.enabled(), rule.version(), AlertSummary.from(view.alert()));
    }
}
