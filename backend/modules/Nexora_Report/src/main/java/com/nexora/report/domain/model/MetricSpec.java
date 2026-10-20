package com.nexora.report.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;

/**
 * 度量（{@code 02} §3.2 —— 「对哪列做什么聚合」）。
 *
 * @param field     列名（非空、无空白）
 * @param aggregate 聚合方式
 * @param label     显示名（可空 → 默认 {@code SUM(amount)}）
 */
public record MetricSpec(String field, AggregateType aggregate, String label) {

    /** 标签上限（与库层 `varchar(64)` 同宽）。 */
    public static final int MAX_LABEL_LENGTH = 64;

    /**
     * 构造（校验形状）。
     *
     * @param field     列名
     * @param aggregate 聚合方式
     * @param label     显示名（可空）
     */
    public MetricSpec {
        if (field == null || field.isBlank()) {
            throw new NexoraException(ReportErrorCode.REPORT_METRIC_INVALID, "度量必须指定字段");
        }
        field = field.trim();
        for (int index = 0; index < field.length(); index++) {
            if (Character.isWhitespace(field.charAt(index))) {
                throw new NexoraException(
                        ReportErrorCode.REPORT_METRIC_INVALID, "度量字段不得包含空白：" + field);
            }
        }
        if (aggregate == null) {
            throw new NexoraException(ReportErrorCode.REPORT_METRIC_INVALID, "度量必须指定聚合方式");
        }
        if (label == null || label.isBlank()) {
            label = aggregate.name() + "(" + field + ")";
        } else {
            label = label.trim();
            if (label.length() > MAX_LABEL_LENGTH) {
                throw new NexoraException(
                        ReportErrorCode.REPORT_METRIC_INVALID,
                        "度量标签不能超过 " + MAX_LABEL_LENGTH + " 个字符");
            }
        }
    }
}
