package com.nexora.iam.application.command;

/**
 * 授予角色命令。
 *
 * <p>必须携带<strong>完整上下文</strong>（作用域类型 + 作用域标识 + 数据范围），
 * 否则会串权限（{@code 01-module-design.md} §8.1）。
 *
 * @param roleId         角色标识
 * @param scopeType      作用域类型，必须与角色作用域一致
 * @param scopeId        作用域标识
 * @param dataScopeType  数据范围类型
 * @param dataScopeValue 数据范围参数，JSON 数组字符串
 * @param confirmed      是否已二次确认；授予 {@code PLATFORM_ADMIN} 为高危操作
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record AssignRoleCommand(
        long roleId,
        String scopeType,
        long scopeId,
        String dataScopeType,
        String dataScopeValue,
        boolean confirmed) {
}
