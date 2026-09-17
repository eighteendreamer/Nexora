package com.nexora.system.api;

/**
 * 字典项只读快照。
 *
 * <p>只含展示所需的标量，不含 {@code typeId} 与 {@code tenantId}：调用方拿到的
 * 已经是「某租户某字典类型下的项」，再回传租户标识只会诱导调用方自己去拼查询条件，
 * 而它没有权限那样做。
 *
 * @param id        字典项标识
 * @param code      项编码
 * @param label     展示文案
 * @param value     实际值
 * @param sortOrder 排序
 * @param enabled   是否启用
 */
public record DictionaryItemSnapshot(
        Long id, String code, String label, String value, int sortOrder, boolean enabled) {
}
