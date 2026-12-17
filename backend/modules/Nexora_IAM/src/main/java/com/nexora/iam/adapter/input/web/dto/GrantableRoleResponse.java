package com.nexora.iam.adapter.input.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/** 可授予角色，仅返回通过授权上限校验的候选。 */
public record GrantableRoleResponse(
        RoleResponse role,
        boolean grantable,
        @JsonInclude(JsonInclude.Include.ALWAYS) String blockedReason) {
}
