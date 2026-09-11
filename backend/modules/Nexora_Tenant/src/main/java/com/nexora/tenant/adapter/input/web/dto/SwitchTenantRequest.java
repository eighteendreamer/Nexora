package com.nexora.tenant.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 切换租户请求。
 *
 * @param tenantId 目标租户标识
 */
public record SwitchTenantRequest(@NotNull(message = "租户标识不能为空") Long tenantId) {
}
