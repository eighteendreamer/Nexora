package com.nexora.system.application.command;

/**
 * 创建字典类型命令。
 *
 * <p>创建出来的类型 {@code builtIn = false}：内置类型由迁移脚本注入，
 * 界面不该有能力把自建类型伪装成内置（内置类型不可删除，伪装等于绕开删除保护）。
 *
 * @param code        字典编码，租户内唯一且创建后不可变
 * @param name        字典名称
 * @param description 说明，可为 {@code null}
 */
public record CreateDictionaryTypeCommand(String code, String name, String description) {
}
