package com.nexora.report.domain.model;

import com.nexora.report.domain.ReportErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.Locale;

/**
 * 度量聚合方式（{@code 02} §3.2 —— **恰好 5 种**）。
 *
 * <h2>⚠️ 为什么没有中位数 / 分位数</h2>
 * <p>它们需要**全量数据**（或至少全部值），而源数据可能已被 M17 的行数帽截断
 * （{@code 00} §六 #1）—— 在截断的数据上算中位数会给出一个**看起来精确的错数**。
 */
public enum AggregateType {

    /** 求和（解析失败的值为 {@code null}，不计入）。 */
    SUM,

    /** 平均（{@code sum / count}，{@code count == 0} → {@code null}）。 */
    AVG,

    /** 计数（⚠️ 数的是**非 null** 的值；解析失败仍算「有值」—— 见 {@code 02} §6.2 规则 4）。 */
    COUNT,

    /** 最小。 */
    MIN,

    /** 最大。 */
    MAX;

    /**
     * 解析（大小写不敏感）。
     *
     * @param raw 原始值（可空）
     * @return 枚举
     * @throws NexoraException 不在 5 种里（400）
     */
    public static AggregateType parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_METRIC_INVALID, "必须指定聚合方式（SUM/AVG/COUNT/MIN/MAX）");
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (AggregateType type : values()) {
            if (type.name().equals(normalized)) {
                return type;
            }
        }
        throw new NexoraException(
                ReportErrorCode.REPORT_METRIC_INVALID,
                "聚合方式只能是 SUM / AVG / COUNT / MIN / MAX，实际：" + raw);
    }
}
