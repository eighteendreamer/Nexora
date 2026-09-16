package com.nexora.iam.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 授予角色请求（含数据范围）。
 *
 * @param roleId         角色标识
 * @param scopeType      作用域类型，必须与角色作用域一致
 * @param scopeId        作用域标识：PLATFORM=0，TENANT=租户标识，ORGANIZATION=企业标识
 * @param dataScopeType  数据范围类型
 * @param dataScopeValue 数据范围参数（企业/部门 id 的 JSON 数组），ALL 与 SELF 时为空
 * @param confirmed      是否已二次确认
 */
public record AssignRoleRequest(
        @NotNull(message = "角色标识不能为空") Long roleId,
        @NotBlank(message = "作用域类型不能为空") String scopeType,
        @NotNull(message = "作用域标识不能为空") Long scopeId,
        @NotBlank(message = "数据范围类型不能为空") String dataScopeType,
        String dataScopeValue,
        @NotNull(message = "必须显式声明是否已二次确认") Boolean confirmed) {
}
