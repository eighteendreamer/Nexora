package com.nexora.tenant.adapter.input.web.dto;

import com.nexora.tenant.domain.model.TenantFeature;

/**
 * 租户功能开关响应。
 *
 * @param featureKey 开关标识
 * @param enabled    是否启用
 * @param config     附加配置，可为空
 */
public record FeatureResponse(String featureKey, boolean enabled, String config) {

    /**
     * 由领域对象转换。
     *
     * @param feature 开关聚合
     * @return 响应 DTO
     */
    public static FeatureResponse from(TenantFeature feature) {
        return new FeatureResponse(
                feature.getFeatureKey().value(), feature.isEnabled(), feature.getConfig());
    }
}
