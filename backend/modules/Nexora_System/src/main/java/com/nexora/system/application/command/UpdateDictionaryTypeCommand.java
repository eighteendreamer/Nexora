package com.nexora.system.application.command;

/**
 * 修改字典类型命令（部分更新）。
 *
 * <p>编码不在命令里：字典编码是各模块引用下拉项的稳定标识，改了会让引用方取不到值。
 *
 * @param name        新名称，{@code null} 表示不改
 * @param description 新说明，{@code null} 表示不改
 */
public record UpdateDictionaryTypeCommand(String name, String description) {
}
