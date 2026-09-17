package com.nexora.system.application.command;

/**
 * 删除菜单命令（高危，需二次确认）。
 *
 * <p>删除会同时打断 M03 已建立的角色-菜单关联（{@code MenuCatalogChangedEvent} 会让
 * M03 去检查引用），因此按 {@code 04-api-contract.md} §2 要求显式确认。
 *
 * @param confirmed 是否已二次确认
 */
public record DeleteMenuCommand(boolean confirmed) {
}
