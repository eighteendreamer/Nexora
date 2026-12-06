package com.nexora.monitor.application.command;

import com.nexora.monitor.domain.model.AlertSeverity;
import com.nexora.monitor.domain.model.AlertSource;
import com.nexora.monitor.domain.model.Comparator;
import com.nexora.monitor.domain.model.MetricKind;
import java.math.BigDecimal;
import java.util.List;

/**
 * 新建 / 修改告警规则的命令。
 *
 * <h2>⚠️⚠️ {@code source} 与它的字段必须<u>恰好</u>匹配</h2>
 * <p>{@code METRIC} ⇔ 有 {@code metricKind}/{@code comparator}/{@code threshold}
 * 且<strong>没有</strong> {@code probeId}；{@code PROBE} ⇔ 反之。
 * ⚠️ 判定<strong>不在本记录里</strong> —— 它在 {@code AlertRule} 的构造器里
 * （唯一无法绕过的位置），本记录只负责把值搬过去。
 *
 * <h2>⚠️ {@code enabled} 用装箱类型 —— {@code null} 是「不改」，不是「停用」</h2>
 * <p>{@code MEMORY.md} 2.14：用 {@code boolean} 会让「PATCH 不带它」被读成 {@code false}
 * → <strong>编辑一次规则就把它停用了</strong>，而<strong>告警静默地不再触发</strong>。
 *
 * <h2>⚠️ {@code channels} 是不透明字符串</h2>
 * <p>取值是 M20 的渠道名 —— 本模块<strong>不</strong> import M20 的 {@code domain} 类型
 * （模块边界），也<strong>不自造</strong>封闭集（那会是同一规则的<strong>第二份实现</strong>）。
 * 取值合法性由 M20 在<strong>投递时</strong>判。
 *
 * @param name                规则名（租户内唯一）
 * @param source              触发来源
 * @param metricKind          指标（仅 {@code METRIC}）
 * @param comparator          比较符（仅 {@code METRIC}）
 * @param threshold           阈值（仅 {@code METRIC}）
 * @param probeId             探测项（仅 {@code PROBE}）
 * @param consecutiveBreaches 连续 N 次满足才触发
 * @param severity            级别
 * @param silenceMinutes      沉默期（分钟）
 * @param channels            通知渠道
 * @param enabled             是否启用；⚠️ <strong>{@code null} = 不改</strong>
 * @param version             乐观锁版本；⚠️ <strong>更新时必填</strong>
 * @param confirmed           二次确认（⚠️ 改规则会<strong>静默改变告警行为</strong>）
 * @param serverId            指定生效服务器（仅 {@code METRIC} 可选；{@code null} = 全部服务器）
 * @param runbookUrl          Runbook 应急处置链接（可选）
 */
public record SaveAlertRuleCommand(
        String name,
        AlertSource source,
        MetricKind metricKind,
        Comparator comparator,
        BigDecimal threshold,
        Long probeId,
        int consecutiveBreaches,
        AlertSeverity severity,
        int silenceMinutes,
        List<String> channels,
        Boolean enabled,
        Long version,
        Boolean confirmed,
        Long serverId,
        String runbookUrl) {

    /**
     * 兼容旧构造器（不含指定服务器与 Runbook 链接）。
     *
     * @param name                规则名
     * @param source              触发来源
     * @param metricKind          指标
     * @param comparator          比较符
     * @param threshold           阈值
     * @param probeId             探测项
     * @param consecutiveBreaches 去抖次数
     * @param severity            级别
     * @param silenceMinutes      沉默期
     * @param channels            通知渠道
     * @param enabled             是否启用
     * @param version             版本
     * @param confirmed           二次确认
     */
    public SaveAlertRuleCommand(
            String name,
            AlertSource source,
            MetricKind metricKind,
            Comparator comparator,
            BigDecimal threshold,
            Long probeId,
            int consecutiveBreaches,
            AlertSeverity severity,
            int silenceMinutes,
            List<String> channels,
            Boolean enabled,
            Long version,
            Boolean confirmed) {
        this(name, source, metricKind, comparator, threshold, probeId,
                consecutiveBreaches, severity, silenceMinutes, channels,
                enabled, version, confirmed, null, null);
    }
}
