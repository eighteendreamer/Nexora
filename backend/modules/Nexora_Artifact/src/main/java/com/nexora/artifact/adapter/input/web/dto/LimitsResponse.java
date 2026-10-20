package com.nexora.artifact.adapter.input.web.dto;

import com.nexora.artifact.application.LimitsView;

/**
 * 限额响应（{@code 04} §2.4 端点 12）。
 *
 * @param maxFileSizeBytes 单文件上限（字节）
 * @param maxRetentionDays 保留期上限（天）
 * @param pageMaxSize      分页上限
 */
public record LimitsResponse(long maxFileSizeBytes, int maxRetentionDays, int pageMaxSize) {

    /**
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static LimitsResponse from(LimitsView view) {
        return new LimitsResponse(
                view.maxFileSizeBytes(), view.maxRetentionDays(), view.pageMaxSize());
    }
}
