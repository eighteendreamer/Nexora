package com.nexora.iam.application.command;

import java.util.List;

/**
 * 替换角色可见菜单命令（<strong>全量替换</strong>语义）。
 *
 * @param menuIds 菜单标识集合
 */
public record ReplaceRoleMenusCommand(List<Long> menuIds) {

    public ReplaceRoleMenusCommand {
        menuIds = menuIds == null ? List.of() : List.copyOf(menuIds);
    }
}
