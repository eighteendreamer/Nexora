package com.nexora.iam.application.command;

import java.util.List;

/**
 * 替换角色权限点命令（<strong>全量替换</strong>语义）。
 *
 * <p>用「一次提交一个完整集合」而不是「逐个增删」：权限集合的正确性更容易
 * 审计与回滚（决策 D27）。
 *
 * <p>{@code confirmed} 在内置角色或含高危权限点的变更上必须为 {@code true}：
 * 改一个角色的权限点会同时改变所有持有该角色的人的权限
 * （{@code 05-permission-matrix.md} §6）。
 *
 * @param permissions 权限点编码集合
 * @param confirmed   是否已二次确认
 */
public record ReplaceRolePermissionsCommand(List<String> permissions, boolean confirmed) {

    public ReplaceRolePermissionsCommand {
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
    }
}
