package com.nexora.log.adapter.input.web.dto;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.application.command.SaveLogRuleCommand;
import com.nexora.log.domain.model.AlertSeverity;
import com.nexora.log.domain.model.ConditionKind;
import java.util.List;

/**
 * 保存日志规则的请求体（{@code 04} §3.4）。
 *
 * <p>⚠️ {@code pattern} 的三种取值：{@code null} = <b>不改</b>；空串 = <b>清空</b>
 * （配合把条件类型改成 {@code VOLUME}）；非空 = 覆盖 —— 详见 {@code LogRule#update}。
 *
 * @param name           规则名
 * @param sourceId       盯的源
 * @param conditionKind  条件类型（{@code KEYWORD} / {@code REGEX} / {@code VOLUME}）
 * @param pattern        匹配模式（见上）
 * @param windowSeconds  回看窗口（秒）
 * @param threshold      阈值
 * @param severity       级别（{@code WARNING} / {@code CRITICAL}）
 * @param silenceMinutes 冷却（分钟）
 * @param channels       通知渠道
 * @param enabled        启用态（可空 = 不改）
 * @param version        乐观锁版本（仅修改）
 * @param confirmed      二次确认
 */
public record SaveLogRuleRequest(
        String name,
        Long sourceId,
        String conditionKind,
        String pattern,
        Integer windowSeconds,
        Integer threshold,
        String severity,
        Integer silenceMinutes,
        List<String> channels,
        Boolean enabled,
        Long version,
        Boolean confirmed) {

    /**
     * 转命令（枚举解析失败 → 400）。
     *
     * @return 命令
     */
    public SaveLogRuleCommand toCommand() {
        return new SaveLogRuleCommand(
                name, sourceId, parseCondition(conditionKind), pattern, windowSeconds, threshold,
                parseSeverity(severity), silenceMinutes, channels, enabled, version, confirmed);
    }

    /**
     * 解析条件类型。
     *
     * @param raw 原文（可空）
     * @return 枚举（可空）
     */
    private static ConditionKind parseCondition(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return ConditionKind.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "条件类型只能是 KEYWORD / REGEX / VOLUME：" + raw);
        }
    }

    /**
     * 解析级别。
     *
     * @param raw 原文（可空）
     * @return 枚举（可空）
     */
    private static AlertSeverity parseSeverity(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return AlertSeverity.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "级别只能是 WARNING / CRITICAL：" + raw);
        }
    }
}
