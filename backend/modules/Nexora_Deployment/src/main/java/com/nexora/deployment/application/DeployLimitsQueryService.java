package com.nexora.deployment.application;

import com.nexora.deployment.infrastructure.DeploySettings;
import org.springframework.stereotype.Component;

/**
 * 限额查询（{@code 04} §2.3 端点 18）。
 *
 * <p>⚠️ 存在的理由是<strong>前端不要在界面上硬编码上限</strong>：
 * 「重试最多 10 次」如果写死在表单里，配置一收紧（比如租户改成 5），
 * 表单会放过 6 次然后被后端 400 —— 用户看到的错与表单说的规则矛盾。
 */
@Component("deployLimitsQueryService")
public class DeployLimitsQueryService {

    private final DeploySettings settings;

    /**
     * 构造。
     *
     * @param settings 配置读取
     */
    public DeployLimitsQueryService(DeploySettings settings) {
        this.settings = settings;
    }

    /**
     * 当前租户的限额。
     *
     * @param tenantId 租户
     * @return 视图
     */
    public DeployLimitsView view(long tenantId) {
        return DeployLimitsView.of(settings.maxOutputKb(tenantId), settings.targetLimits(tenantId));
    }
}
