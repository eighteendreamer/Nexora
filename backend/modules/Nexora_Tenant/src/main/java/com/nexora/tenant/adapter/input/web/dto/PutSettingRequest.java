package com.nexora.tenant.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 写入租户配置请求。
 *
 * @param value     配置值
 * @param valueType 值类型：STRING / NUMBER / BOOLEAN / JSON
 */
public record PutSettingRequest(
        @NotBlank(message = "配置值不能为空") String value,
        @NotBlank(message = "配置值类型不能为空") String valueType) {
}
