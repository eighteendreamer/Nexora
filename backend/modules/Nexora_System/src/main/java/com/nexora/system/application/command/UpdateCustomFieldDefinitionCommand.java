package com.nexora.system.application.command;

/**
 * 修改自定义字段定义命令（部分更新）。
 *
 * <p>字段编码与字段类型<strong>不在命令里</strong>：编码是业务模块回填取值时的引用键；
 * 类型一旦改动，已存取值可能再也解析不回去（比如 {@code string} 改 {@code number}），
 * 而这些值分散在各业务模块的表里，本模块无法一次性修正。
 * 需要换类型就新建一个字段并把取值迁过去——迁移是显式的，才不会有人不知情地丢数据。
 *
 * @param label        新展示名，{@code null} 表示不改
 * @param required     是否必填，{@code null} 表示不改
 * @param defaultValue 新默认值，{@code null} 表示不改
 * @param options      新选项（JSON），{@code null} 表示不改
 * @param validation   新校验规则（JSON），{@code null} 表示不改
 * @param sortOrder    新排序，{@code null} 表示不改
 * @param enabled      是否启用，{@code null} 表示不改
 */
public record UpdateCustomFieldDefinitionCommand(
        String label,
        Boolean required,
        String defaultValue,
        String options,
        String validation,
        Integer sortOrder,
        Boolean enabled) {
}
