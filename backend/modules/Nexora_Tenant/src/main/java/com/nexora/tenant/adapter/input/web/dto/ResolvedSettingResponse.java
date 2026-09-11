package com.nexora.tenant.adapter.input.web.dto;

import com.nexora.tenant.application.query.ResolvedSetting;

/**
 * 配置解析响应，含来源。
 *
 * @param key    配置键
 * @param value  生效值
 * @param type   值类型
 * @param source 来源：TENANT / PLATFORM / CODE
 */
public record ResolvedSettingResponse(String key, String value, String type, String source) {

    /**
     * 由应用层结果转换。
     *
     * @param resolved 解析结果
     * @return 响应 DTO
     */
    public static ResolvedSettingResponse from(ResolvedSetting resolved) {
        return new ResolvedSettingResponse(
                resolved.key(), resolved.value(), resolved.type(), resolved.source().name());
    }
}
