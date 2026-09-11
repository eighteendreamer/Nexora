package com.nexora.tenant.adapter.input.web.dto;

import com.nexora.tenant.domain.model.TenantSetting;
import java.time.Instant;

/**
 * 租户配置响应。
 *
 * @param key       配置键
 * @param value     配置值
 * @param valueType 值类型
 * @param updatedAt 更新时间
 */
public record SettingResponse(String key, String value, String valueType, Instant updatedAt) {

    /**
     * 由领域对象转换。
     *
     * @param setting 配置聚合
     * @return 响应 DTO
     */
    public static SettingResponse from(TenantSetting setting) {
        return new SettingResponse(
                setting.getKey().value(),
                setting.getValue().raw(),
                setting.getValue().type().name(),
                setting.getUpdatedAt());
    }
}
