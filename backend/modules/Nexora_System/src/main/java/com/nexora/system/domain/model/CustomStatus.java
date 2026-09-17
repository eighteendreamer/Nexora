package com.nexora.system.domain.model;

import java.util.Objects;

/**
 * 自定义状态定义。
 *
 * <p><strong>第一阶段只存定义，不做流转引擎</strong>（决策 D17）：流转合法性依赖
 * 每个业务对象自己的规则（谁能从「待评审」改到「已通过」），放进通用模块会变成
 * 业务逻辑的垃圾场。
 *
 * @param id         标识
 * @param tenantId   租户标识
 * @param entityType 业务对象类型
 * @param code       状态编码
 * @param label      展示名
 * @param color      颜色（十六进制），可空
 * @param initial    是否初始状态
 * @param finalState 是否终态
 * @param sortOrder  排序
 */
public record CustomStatus(
        Long id,
        long tenantId,
        String entityType,
        String code,
        String label,
        String color,
        boolean initial,
        boolean finalState,
        int sortOrder) {

    public CustomStatus {
        Objects.requireNonNull(code, "状态编码不能为空");
        Objects.requireNonNull(entityType, "业务对象类型不能为空");
        if (label == null || label.isBlank()) {
            throw new IllegalArgumentException("状态展示名不能为空");
        }
    }

    /**
     * 构造状态定义。
     *
     * @param id         标识
     * @param tenantId   租户标识
     * @param entityType 业务对象类型
     * @param code       编码
     * @param label      展示名
     * @param color      颜色
     * @param initial    是否初始状态
     * @param finalState 是否终态
     * @param sortOrder  排序
     * @return 状态定义
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static CustomStatus of(
            Long id,
            long tenantId,
            String entityType,
            String code,
            String label,
            String color,
            boolean initial,
            boolean finalState,
            int sortOrder) {
        return new CustomStatus(
                id, tenantId, entityType, code, label, color, initial, finalState, sortOrder);
    }
}
