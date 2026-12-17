package com.nexora.iam.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 建号时的初始角色，作用域类型由服务端解析。 */
public record UserRoleAssignmentRequest(
        @NotNull @Positive Long roleId, @Positive Long organizationId) {
}
