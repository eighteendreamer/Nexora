package com.nexora.iam.application.command;

/**
 * 创建角色命令。
 *
 * @param code        角色编码，租户内唯一且创建后不可变
 * @param name        角色名称
 * @param scope       作用域：PLATFORM / TENANT / ORGANIZATION
 * @param description 描述，可为 {@code null}
 */
public record CreateRoleCommand(String code, String name, String scope, String description) {
}
