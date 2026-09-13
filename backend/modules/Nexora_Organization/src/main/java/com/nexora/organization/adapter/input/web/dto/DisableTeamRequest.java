package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 停用团队请求。
 *
 * @param reason 停用原因，写入审计
 */
public record DisableTeamRequest(@NotBlank(message = "停用原因不能为空") String reason) {
}
