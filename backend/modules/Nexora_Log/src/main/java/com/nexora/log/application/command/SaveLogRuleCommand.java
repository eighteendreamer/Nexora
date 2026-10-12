package com.nexora.log.application.command;

import com.nexora.log.domain.model.AlertSeverity;
import com.nexora.log.domain.model.ConditionKind;
import java.util.List;

/**
 * 保存日志规则的命令（新建 / 修改共用一个形状 —— {@code 04} §3.4）。
 *
 * <p>⚠️ 可空字段语义：<strong>{@code null} = 不改</strong>（PATCH）；
 * ⚠️ {@code pattern} 例外：<strong>空串 = 清空</strong>（配合把条件类型改成 {@code VOLUME}）——
 * 见 {@code LogRule#update} 的 javadoc。
 *
 * @param name           规则名
 * @param sourceId       盯的源（新建必填）
 * @param conditionKind  条件类型
 * @param pattern        匹配模式（见上）
 * @param windowSeconds  回看窗口（秒）
 * @param threshold      阈值
 * @param severity       级别
 * @param silenceMinutes 冷却（分钟）
 * @param channels       通知渠道
 * @param enabled        启用态
 * @param version        乐观锁版本（**仅修改必填**）
 * @param confirmed      二次确认（高危 —— 缺省由服务层判 428，不是 400）
 */
public record SaveLogRuleCommand(
        String name,
        Long sourceId,
        ConditionKind conditionKind,
        String pattern,
        Integer windowSeconds,
        Integer threshold,
        AlertSeverity severity,
        Integer silenceMinutes,
        List<String> channels,
        Boolean enabled,
        Long version,
        Boolean confirmed) {
}
