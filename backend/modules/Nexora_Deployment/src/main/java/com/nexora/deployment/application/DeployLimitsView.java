package com.nexora.deployment.application;

import com.nexora.deployment.domain.model.TargetLimits;

/**
 * 限额视图（{@code 04} §2.3 端点 18）。
 *
 * <p>⚠️ 它存在的理由是<strong>前端不要在界面上硬编码上限</strong>：
 * 「重试最多 10 次」如果写死在表单里，配置一收紧（比如租户改成 5），
 * 表单会放过 6 次然后被后端 400 —— 用户看到的错与表单说的规则矛盾。
 *
 * @param maxOutputKb                    每阶段输出截断上限（KB）
 * @param maxCommandLength               单段命令长度上限
 * @param maxHealthCheckRetries          健康检查重试上限
 * @param maxHealthCheckIntervalSeconds  健康检查间隔上限（秒）
 * @param maxHealthCheckTotalSeconds     健康检查总时长上限（秒）
 */
public record DeployLimitsView(
        int maxOutputKb,
        int maxCommandLength,
        int maxHealthCheckRetries,
        int maxHealthCheckIntervalSeconds,
        int maxHealthCheckTotalSeconds) {

    /**
     * 由配置构造。
     *
     * @param maxOutputKb 输出上限（KB）
     * @param limits      目标上限集合
     * @return 视图
     */
    public static DeployLimitsView of(int maxOutputKb, TargetLimits limits) {
        return new DeployLimitsView(
                maxOutputKb,
                limits.maxCommandLength(),
                limits.maxHealthCheckRetries(),
                limits.maxHealthCheckIntervalSeconds(),
                limits.maxHealthCheckTotalSeconds());
    }
}
