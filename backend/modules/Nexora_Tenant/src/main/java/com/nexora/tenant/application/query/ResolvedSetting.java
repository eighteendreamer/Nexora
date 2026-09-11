package com.nexora.tenant.application.query;

/**
 * 配置解析结果，含值的来源。
 *
 * @param key    配置键
 * @param value  生效值
 * @param type   值类型
 * @param source 来源
 */
public record ResolvedSetting(String key, String value, String type, ValueSource source) {

    /** 配置值的来源。 */
    public enum ValueSource {
        /** 租户自身覆盖。 */
        TENANT,
        /** 平台默认值（M04 System 交付后接入）。 */
        PLATFORM,
        /** 代码内置默认值。 */
        CODE
    }
}
