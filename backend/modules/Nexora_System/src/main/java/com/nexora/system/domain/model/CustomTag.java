package com.nexora.system.domain.model;

import java.util.Objects;

/**
 * 自定义标签定义。
 *
 * @param id         标识
 * @param tenantId   租户标识
 * @param entityType 业务对象类型
 * @param code       标签编码
 * @param label      展示名
 * @param color      颜色（十六进制），可空
 */
public record CustomTag(Long id, long tenantId, String entityType, String code, String label, String color) {

    public CustomTag {
        Objects.requireNonNull(code, "标签编码不能为空");
        Objects.requireNonNull(entityType, "业务对象类型不能为空");
        if (label == null || label.isBlank()) {
            throw new IllegalArgumentException("标签展示名不能为空");
        }
    }

    /**
     * 构造标签定义。
     *
     * @param id         标识
     * @param tenantId   租户标识
     * @param entityType 业务对象类型
     * @param code       编码
     * @param label      展示名
     * @param color      颜色
     * @return 标签定义
     */
    public static CustomTag of(
            Long id, long tenantId, String entityType, String code, String label, String color) {
        return new CustomTag(id, tenantId, entityType, code, label, color);
    }
}
