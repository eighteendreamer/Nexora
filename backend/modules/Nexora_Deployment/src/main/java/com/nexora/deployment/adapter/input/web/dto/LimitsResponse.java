package com.nexora.deployment.adapter.input.web.dto;

import com.nexora.deployment.application.DeployLimitsView;

/**
 * 限额响应（{@code 04} §2.3 端点 18 —— 前端**不硬编码**上限）。
 *
 * @param maxOutputKb                   每阶段输出截断上限（KB）
 * @param maxCommandLength              单段命令长度上限
 * @param maxHealthCheckRetries         健康检查重试上限
 * @param maxHealthCheckIntervalSeconds 健康检查间隔上限（秒）
 * @param maxHealthCheckTotalSeconds    健康检查总时长上限（秒）
 */
public record LimitsResponse(
        int maxOutputKb,
        int maxCommandLength,
        int maxHealthCheckRetries,
        int maxHealthCheckIntervalSeconds,
        int maxHealthCheckTotalSeconds) {

    /**
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static LimitsResponse from(DeployLimitsView view) {
        return new LimitsResponse(
                view.maxOutputKb(),
                view.maxCommandLength(),
                view.maxHealthCheckRetries(),
                view.maxHealthCheckIntervalSeconds(),
                view.maxHealthCheckTotalSeconds());
    }
}
