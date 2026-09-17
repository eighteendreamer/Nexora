package com.nexora.system.application.command;

/**
 * 创建字典项命令。
 *
 * <p>所属字典类型由服务方法显式传入（而不是放在命令里）：{@code typeId} 来自请求路径，
 * 与租户标识一样属于「上下文」，不该由请求体自报。
 *
 * @param code      项编码，同一类型内唯一
 * @param label     展示文案
 * @param value     实际值，可为 {@code null}
 * @param sortOrder 排序
 * @param enabled   是否启用，{@code null} 视为启用
 */
public record CreateDictionaryItemCommand(
        String code, String label, String value, int sortOrder, Boolean enabled) {
}
