package com.nexora.tenant.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 变更租户状态请求。
 *
 * @param reason    变更原因，写入审计
 * @param confirmed 是否已二次确认；高危操作必须为 true（实施文档 §58）
 */
public record ChangeTenantStatusRequest(
        @NotBlank(message = "变更原因不能为空") String reason, boolean confirmed) {
}
