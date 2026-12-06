package com.nexora.monitor.adapter.input.web.dto;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.application.command.SaveAlertRuleCommand;
import com.nexora.monitor.domain.MonitorErrorCode;
import com.nexora.monitor.domain.model.AlertSeverity;
import com.nexora.monitor.domain.model.AlertSource;
import com.nexora.monitor.domain.model.Comparator;
import com.nexora.monitor.domain.model.MetricKind;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

/**
 * 新建 / 修改告警规则的请求（{@code 04-api-contract} §2.5 端点 14 + {@code PATCH}）。
 *
 * <h2>⚠️⚠️ 「{@code source} 与它的字段恰好匹配」<u>不</u>在这里判</h2>
 * <p>它由 {@code AlertRule} 的构造器判（唯一无法绕过的位置）——
 * 这里<strong>只做类型解析</strong>。⚠️ 若在这里也判一次，就成了
 * <strong>同一条规则的第二份实现</strong>，而两份迟早不一致
 * （{@code MEMORY.md} 1.8）。
 *
 * <h2>⚠️ 解析失败一律转成带错误码的异常</h2>
 * <p>{@code valueOf} 抛的 {@code IllegalArgumentException} 会被通用异常处理器变成
 * <strong>500</strong>（{@code MEMORY.md} 4.6：客户端错误报成「服务器内部错误」
 * 会污染 5xx 告警）。
 *
 * <h2>⚠️ {@code confirmed} 不在这里加 {@code @NotNull}</h2>
 * <p>缺它要的是 <strong>428 {@code CONFIRMATION_REQUIRED}</strong>（「你确定吗」），
 * 而不是 400（「你写错了」）—— 判定交给 {@code CommandSupport.requireConfirmed}。
 *
 * @param name                规则名
 * @param source              触发来源（{@code METRIC} / {@code PROBE}）
 * @param metricKind          指标（仅 {@code METRIC}）
 * @param comparator          比较符（仅 {@code METRIC}）
 * @param threshold           阈值（仅 {@code METRIC}）
 * @param probeId             探测项（仅 {@code PROBE}）
 * @param consecutiveBreaches 连续 N 次满足才触发
 * @param severity            级别（{@code WARNING} / {@code CRITICAL}）
 * @param silenceMinutes      沉默期（分钟）
 * @param channels            通知渠道（<strong>不透明字符串</strong>）
 * @param enabled             是否启用；⚠️ <strong>{@code null} = 不改</strong>
 * @param version             乐观锁版本；⚠️ <strong>更新时必填</strong>
 * @param confirmed           二次确认
 * @param serverId            指定生效服务器（仅 {@code METRIC} 可选；{@code null} = 全部服务器）
 * @param runbookUrl          Runbook 应急处置链接（可选）
 */
public record SaveAlertRuleRequest(
        @NotBlank String name,
        @NotBlank String source,
        String metricKind,
        String comparator,
        BigDecimal threshold,
        Long probeId,
        @NotNull @Min(1) Integer consecutiveBreaches,
        @NotBlank String severity,
        @NotNull @Min(0) @Max(10080) Integer silenceMinutes,
        @NotEmpty List<String> channels,
        Boolean enabled,
        Long version,
        Boolean confirmed,
        Long serverId,
        @Size(max = 512, message = "Runbook 链接不能超过 512 个字符") String runbookUrl) {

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
    public SaveAlertRuleRequest(
            String name,
            String source,
            String metricKind,
            String comparator,
            BigDecimal threshold,
            Long probeId,
            Integer consecutiveBreaches,
            String severity,
            Integer silenceMinutes,
            List<String> channels,
            Boolean enabled,
            Long version,
            Boolean confirmed) {
        this(name, source, metricKind, comparator, threshold, probeId,
                consecutiveBreaches, severity, silenceMinutes, channels,
                enabled, version, confirmed, null, null);
    }

    /**
     * 转成应用层命令。
     *
     * @return 命令
     * @throws NexoraException 任一枚举取值非法（→ 400）
     */
    public SaveAlertRuleCommand toCommand() {
        return new SaveAlertRuleCommand(
                name,
                parse(source, AlertSource.class, "触发来源"),
                metricKind == null ? null : parse(metricKind, MetricKind.class, "指标"),
                comparator == null ? null : parse(comparator, Comparator.class, "比较符"),
                threshold,
                probeId,
                consecutiveBreaches,
                parse(severity, AlertSeverity.class, "告警级别"),
                silenceMinutes,
                channels,
                enabled,
                version,
                confirmed,
                serverId,
                runbookUrl);
    }

    /**
     * 按名字解析一个枚举。
     *
     * <p>⚠️ 复用 {@code MONITOR_SEVERITY_INVALID} 之外的<strong>方向正确</strong>的码：
     * 调用方拿到它要去查的方向是「<strong>我发的取值哪里写错了</strong>」——
     * 而「指标查询参数非法」的语义正是这个（{@code MEMORY.md} 4.5）。
     *
     * @param raw   原始取值
     * @param type  枚举类型
     * @param label 中文字段名（进错误消息）
     * @param <E>   枚举类型
     * @return 枚举值
     * @throws NexoraException 为空或不在枚举内（→ 400）
     */
    private static <E extends Enum<E>> E parse(String raw, Class<E> type, String label) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_METRIC_QUERY_INVALID, label + "不可为空");
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (E candidate : type.getEnumConstants()) {
            if (candidate.name().equals(normalized)) {
                return candidate;
            }
        }
        throw new NexoraException(
                MonitorErrorCode.MONITOR_METRIC_QUERY_INVALID, "未知" + label + "：" + raw);
    }
}
