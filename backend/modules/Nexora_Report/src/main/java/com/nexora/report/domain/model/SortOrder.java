package com.nexora.report.domain.model;

import com.nexora.report.domain.ReportErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.Locale;

/** 排序方向（图表选项）。 */
public enum SortOrder {

    /** 不排序（按分组首次出现的顺序）。 */
    NONE,

    /** 升序。 */
    ASC,

    /** 降序。 */
    DESC;

    /**
     * 解析（可空 → {@link #NONE}）。
     *
     * @param raw 原始值
     * @return 枚举
     * @throws NexoraException 非法值（400）
     */
    public static SortOrder parseOrNone(String raw) {
        if (raw == null || raw.isBlank()) {
            return NONE;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (SortOrder order : values()) {
            if (order.name().equals(normalized)) {
                return order;
            }
        }
        throw new NexoraException(
                ReportErrorCode.REPORT_METRIC_INVALID,
                "排序方向只能是 NONE / ASC / DESC，实际：" + raw);
    }
}
