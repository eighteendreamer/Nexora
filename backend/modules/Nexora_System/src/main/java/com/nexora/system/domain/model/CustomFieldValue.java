package com.nexora.system.domain.model;

import java.util.Objects;

/**
 * 自定义字段取值。
 *
 * <p>值统一字符串存储，按 {@link FieldType} 解析（与系统参数同一思路：
 * 按类型分列的话，每加一种字段类型就要改表结构）。
 *
 * @param id         标识
 * @param tenantId   租户标识
 * @param entityType 业务对象类型
 * @param entityId   业务对象标识
 * @param fieldId    字段定义标识
 * @param value      取值
 */
public record CustomFieldValue(
        Long id, long tenantId, String entityType, long entityId, long fieldId, String value) {

    public CustomFieldValue {
        Objects.requireNonNull(entityType, "业务对象类型不能为空");
        if (entityType.isBlank()) {
            throw new IllegalArgumentException("业务对象类型不能为空");
        }
    }

    /**
     * 构造取值。
     *
     * @param id         标识
     * @param tenantId   租户标识
     * @param entityType 业务对象类型
     * @param entityId   业务对象标识
     * @param fieldId    字段定义标识
     * @param value      取值
     * @return 取值
     */
    public static CustomFieldValue of(
            Long id, long tenantId, String entityType, long entityId, long fieldId, String value) {
        return new CustomFieldValue(id, tenantId, entityType, entityId, fieldId, value);
    }
}
