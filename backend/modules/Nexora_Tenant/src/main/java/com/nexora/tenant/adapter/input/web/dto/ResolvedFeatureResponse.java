package com.nexora.tenant.adapter.input.web.dto;

import com.nexora.tenant.application.query.ResolvedFeature;

/**
 * 开关解析响应，含来源。
 *
 * @param featureKey 开关标识
 * @param enabled    生效状态
 * @param config     附加配置
 * @param source     来源：TENANT / PLATFORM / CODE
 */
public record ResolvedFeatureResponse(
        String featureKey, boolean enabled, String config, String source) {

    /**
     * 由应用层结果转换。
     *
     * @param resolved 解析结果
     * @return 响应 DTO
     */
    public static ResolvedFeatureResponse from(ResolvedFeature resolved) {
        return new ResolvedFeatureResponse(
                resolved.featureKey(), resolved.enabled(), resolved.config(),
                resolved.source().name());
    }
}
