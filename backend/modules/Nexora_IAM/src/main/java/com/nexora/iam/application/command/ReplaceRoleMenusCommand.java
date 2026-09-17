package com.nexora.iam.application.command;

import java.util.List;

/**
 * 替换角色可见菜单命令（<strong>全量替换</strong>语义）。
 *
 * <p>提交的是菜单<strong>编码</strong>而不是标识：编码是跨模块引用的稳定标识，
 * 菜单重建（换 id）不会打断已有角色配置。
 *
 * @param menuCodes 菜单编码集合
 */
public record ReplaceRoleMenusCommand(List<String> menuCodes) {

    public ReplaceRoleMenusCommand {
        menuCodes = menuCodes == null ? List.of() : List.copyOf(menuCodes);
    }
}
