package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.LimitsQueryService;

/**
 * 上限响应（{@code 04} §2.6 端点 25 —— 前端**不硬编码**）。
 *
 * @param stepTimeoutSeconds 单步超时（秒）
 * @param runRetentionDays   运行/日志保留天数
 * @param logSegmentMaxKb    单日志段上限（KB）
 */
public record LimitsResponse(int stepTimeoutSeconds, int runRetentionDays, int logSegmentMaxKb) {

    /**
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static LimitsResponse from(LimitsQueryService.LimitsView view) {
        return new LimitsResponse(
                view.stepTimeoutSeconds(), view.runRetentionDays(), view.logSegmentMaxKb());
    }
}
