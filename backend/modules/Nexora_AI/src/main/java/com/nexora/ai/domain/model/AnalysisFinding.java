package com.nexora.ai.domain.model;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 一条分析结论（{@code 02} §4.3）。
 *
 * <p>⚠️ {@code summary} 的长度上限 2000 是**刻意的**：模型很容易写一屏。
 * 超过 2000 的多半是「复述输入」而不是结论 —— 让它落到库里会把
 * `ai_analysis` 变成 prompt 的副本（与 `01` D2206「不存原文」同一个理由）。
 *
 * @param kind    种类
 * @param summary 结论（非空、≤ 2000）
 */
public record AnalysisFinding(FindingKind kind, String summary) {

    /** 结论长度上限。 */
    public static final int MAX_SUMMARY_LENGTH = 2000;

    /**
     * 构造（校验）。
     *
     * @param kind    种类
     * @param summary 结论
     */
    public AnalysisFinding {
        if (kind == null) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "结论必须指定种类");
        }
        if (summary == null || summary.isBlank()) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "结论内容不能为空");
        }
        String trimmed = summary.trim();
        if (trimmed.length() > MAX_SUMMARY_LENGTH) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID,
                    "单条结论最长 " + MAX_SUMMARY_LENGTH + " 字符，实际：" + trimmed.length());
        }
        summary = trimmed;
    }

    /**
     * 构造。
     *
     * @param kind    种类
     * @param summary 结论
     * @return 值对象
     */
    public static AnalysisFinding of(FindingKind kind, String summary) {
        return new AnalysisFinding(kind, summary);
    }
}
