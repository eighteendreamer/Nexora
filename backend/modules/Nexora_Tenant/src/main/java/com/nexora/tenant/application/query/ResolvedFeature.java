package com.nexora.tenant.application.query;

/**
 * 功能开关解析结果，含状态来源。
 *
 * @param featureKey 开关标识
 * @param enabled    生效状态
 * @param config     附加配置，可为空
 * @param source     来源
 */
public record ResolvedFeature(
        String featureKey, boolean enabled, String config, ResolvedSetting.ValueSource source) {
}
