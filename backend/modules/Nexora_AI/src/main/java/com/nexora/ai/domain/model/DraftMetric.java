package com.nexora.ai.domain.model;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 报表草稿的一个度量（{@code 02} §4.5）。
 *
 * @param column      列名（非空、≤ 64）
 * @param aggregation 聚合方式
 * @param label       展示名（非空、≤ 64）
 */
public record DraftMetric(String column, DraftAggregation aggregation, String label) {

    /** 列名/标签长度上限。 */
    public static final int MAX_TEXT_LENGTH = 64;

    /**
     * 构造（校验）。
     *
     * @param column      列名
     * @param aggregation 聚合
     * @param label       展示名
     */
    public DraftMetric {
        column = requireText(column, "度量列名");
        label = requireText(label, "度量展示名");
        if (aggregation == null) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "度量缺少聚合方式");
        }
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, field + "不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_TEXT_LENGTH) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID, field + "最长 " + MAX_TEXT_LENGTH + " 字符");
        }
        return trimmed;
    }
}
