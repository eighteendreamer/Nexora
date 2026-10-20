package com.nexora.report.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;

/**
 * 图表选项。
 *
 * @param limit  返回行数上限（`[1, 5000]`；默认 100）
 * @param sortBy 排序方向（默认 `NONE`）
 */
public record ChartOptions(int limit, SortOrder sortBy) {

    /** 上限（与 {@code 02} §五 同尺）。 */
    public static final int MAX_LIMIT = 5000;

    /** 默认上限。 */
    public static final int DEFAULT_LIMIT = 100;

    /**
     * 构造（校验范围）。
     *
     * @param limit  上限
     * @param sortBy 排序
     */
    public ChartOptions {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_METRIC_INVALID,
                    "limit 必须在 1–" + MAX_LIMIT + " 之间，实际：" + limit);
        }
        if (sortBy == null) {
            sortBy = SortOrder.NONE;
        }
    }

    /**
     * 默认选项。
     *
     * @return 选项
     */
    public static ChartOptions defaults() {
        return new ChartOptions(DEFAULT_LIMIT, SortOrder.NONE);
    }

    /**
     * 宽松构造（可空字段用默认值 —— 请求体里两个都可空）。
     *
     * @param limit  上限（可空）
     * @param sortBy 排序（可空）
     * @return 选项
     */
    public static ChartOptions of(Integer limit, SortOrder sortBy) {
        return new ChartOptions(
                limit == null ? DEFAULT_LIMIT : limit, sortBy == null ? SortOrder.NONE : sortBy);
    }
}
