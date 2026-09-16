package com.nexora.iam.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 禁用用户请求（高危，需二次确认）。
 *
 * @param reason    禁用原因
 * @param confirmed 是否已二次确认
 */
public record DisableUserRequest(
        @NotBlank(message = "禁用原因不能为空") String reason,
        @NotNull(message = "必须显式声明是否已二次确认") Boolean confirmed) {
}
