package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 接受邀请请求。
 *
 * @param userId 接受邀请的账号标识（由 M03 IAM 提供）
 */
public record AcceptInvitationRequest(@NotBlank(message = "账号标识不能为空") String userId) {
}
