package com.nexora.tenant.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 修改租户成员类型请求。
 *
 * @param memberType 新的成员类型
 */
public record UpdateMemberRequest(@NotBlank(message = "成员类型不能为空") String memberType) {
}
