package com.nexora.log.adapter.input.web.dto;

import com.nexora.log.application.LogSearchService;

/**
 * 上限响应（{@code 04} 端点 9 —— **前端不硬编码领域知识**）。
 *
 * <p>形状摘自 M12 的 {@code GET /monitor/metric-kinds} 的同一手法：
 * 「页面要显示的保留期 / 跨度上限」的值在服务端（可被 M04 配置改）——
 * 前端硬编码会在配置一改就<strong>悄悄说错话</strong>。
 *
 * @param retentionDays 日志保留天数（页面文案：「保留 30 天」）
 * @param maxSpanHours  单次查询跨度上限（小时；时间选择器的预校验）
 * @param maxLimit      条数上限
 */
public record LimitsResponse(int retentionDays, int maxSpanHours, int maxLimit) {

    /**
     * 由服务结果转换。
     *
     * @param limits 服务结果
     * @return 响应
     */
    public static LimitsResponse from(LogSearchService.Limits limits) {
        return new LimitsResponse(
                limits.retentionDays(), limits.maxSpanHours(), limits.maxLimit());
    }
}
