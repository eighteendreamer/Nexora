package com.nexora.system.application.command;

/**
 * 删除字典类型命令（高危，需二次确认）。
 *
 * <p>删除类型会连带删除其<strong>所有字典项</strong>（外键 CASCADE），
 * 且内置类型不可删除（由 {@code DictionaryType#assertDeletable()} 拦截）。
 *
 * @param confirmed 是否已二次确认
 */
public record DeleteDictionaryTypeCommand(boolean confirmed) {
}
