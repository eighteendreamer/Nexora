package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 停用部门请求（高危）。
 *
 * @param reason    停用原因，写入审计
 * @param confirmed 是否已二次确认，必须显式传 {@code true}
 */
public record DisableDepartmentRequest(
        @NotBlank(message = "停用原因不能为空") String reason,
        @NotNull(message = "必须显式声明是否已二次确认") Boolean confirmed) {
}
