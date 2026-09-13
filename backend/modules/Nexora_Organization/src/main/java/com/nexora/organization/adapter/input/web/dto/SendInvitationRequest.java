package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 发出邀请请求。
 *
 * @param email         被邀请人邮箱
 * @param employeeId    关联员工标识，可为空——允许先邀请再补档案
 * @param expiresInDays 有效期天数，可为空表示取默认 7 天
 */
public record SendInvitationRequest(
        @NotBlank(message = "被邀请人邮箱不能为空")
                @Email(message = "邮箱格式不合法")
                @Size(max = 128, message = "邮箱不能超过 128 个字符")
                String email,
        Long employeeId,
        @Positive(message = "有效期天数必须为正整数") Integer expiresInDays) {
}
