package com.nexora.system.application.command;

/**
 * 修改字典项命令（部分更新）。
 *
 * <p>{@code sortOrder} 与 {@code enabled} 用装箱类型：{@code null} 表示「不改」，
 * 避免漏传被静默当作 {@code false} 把字典项停用。
 *
 * @param label     新文案，{@code null} 表示不改
 * @param value     新值，{@code null} 表示不改
 * @param sortOrder 新排序，{@code null} 表示不改
 * @param enabled   是否启用，{@code null} 表示不改
 */
public record UpdateDictionaryItemCommand(
        String label, String value, Integer sortOrder, Boolean enabled) {
}
