package com.nexora.system.adapter.input.web.dto;

import com.nexora.system.domain.model.CustomStatus;

/**
 * 自定义状态定义响应。
 *
 * <p>对应 {@code 04-api-contract.md} §8。
 *
 * @param id         状态标识
 * @param entityType 业务对象类型
 * @param code       状态编码
 * @param label      展示名
 * @param color      颜色（十六进制），可为 {@code null}
 * @param initial    是否初始状态
 * @param finalState 是否终态
 * @param sortOrder  排序
 */
public record CustomStatusResponse(
        Long id,
        String entityType,
        String code,
        String label,
        String color,
        boolean initial,
        boolean finalState,
        int sortOrder) {

    /**
     * 由领域状态定义转换。
     *
     * @param status 状态定义
     * @return 状态定义响应
     */
    public static CustomStatusResponse from(CustomStatus status) {
        return new CustomStatusResponse(
                status.id(),
                status.entityType(),
                status.code(),
                status.label(),
                status.color(),
                status.initial(),
                status.finalState(),
                status.sortOrder());
    }
}
