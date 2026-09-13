package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 禁用员工请求。
 *
 * @param reason 禁用原因，写入审计
 */
public record DisableEmployeeRequest(@NotBlank(message = "禁用原因不能为空") String reason) {
}
