package com.nexora.tenant.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 添加租户成员请求。
 *
 * @param userId     用户标识
 * @param memberType 成员类型：OWNER / ADMIN / MEMBER
 */
public record AddMemberRequest(
        @NotBlank(message = "用户标识不能为空") String userId,
        @NotBlank(message = "成员类型不能为空") String memberType) {
}
