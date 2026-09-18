package com.nexora.audit.api;

import com.nexora.core.common.exception.NexoraException;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * 审计查询窗口。
 *
 * <p><strong>{@code tenantId} 是必填的，且不可缺省</strong>：审计数据含操作人、IP、
 * 设备信息，跨租户读取是严重越权。把租户做成窗口的一部分而不是方法参数，
 * 是为了让「忘了带租户」在类型上就无法表达。
 *
 * <p>{@code maxDays} 由调用方给出而不是这里写死：不同调用方（管理界面、
 * 监控告警、离线分析）对窗口的容忍度不同，写死会让某类调用方被迫接受不合适的限制。
 *
 * @param tenantId 租户标识
 * @param from     起始时间
 * @param to       结束时间
 * @param maxDays  允许的最大跨度（天）
 */
public record AuditQueryWindow(long tenantId, Instant from, Instant to, int maxDays) {

    public AuditQueryWindow {
        Objects.requireNonNull(from, "起始时间不能为空");
        Objects.requireNonNull(to, "结束时间不能为空");
        if (from.isAfter(to)) {
            throw new NexoraException(
                    AuditApiErrorCode.WINDOW_INVALID, "起始时间晚于结束时间：" + from + " > " + to);
        }
        if (maxDays <= 0) {
            throw new NexoraException(AuditApiErrorCode.WINDOW_INVALID, "最大跨度必须为正数：" + maxDays);
        }
        long days = Duration.between(from, to).toDays();
        if (days > maxDays) {
            throw new NexoraException(
                    AuditApiErrorCode.WINDOW_TOO_WIDE,
                    "查询跨度 " + days + " 天超过上限 " + maxDays + " 天，请缩小范围");
        }
    }
}
