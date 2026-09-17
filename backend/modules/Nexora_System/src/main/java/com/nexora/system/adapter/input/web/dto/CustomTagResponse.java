package com.nexora.system.adapter.input.web.dto;

import com.nexora.system.domain.model.CustomTag;

/**
 * 自定义标签定义响应。
 *
 * <p>对应 {@code 04-api-contract.md} §8。
 *
 * @param id         标签标识
 * @param entityType 业务对象类型
 * @param code       标签编码
 * @param label      展示名
 * @param color      颜色（十六进制），可为 {@code null}
 */
public record CustomTagResponse(
        Long id, String entityType, String code, String label, String color) {

    /**
     * 由领域标签定义转换。
     *
     * @param tag 标签定义
     * @return 标签定义响应
     */
    public static CustomTagResponse from(CustomTag tag) {
        return new CustomTagResponse(
                tag.id(), tag.entityType(), tag.code(), tag.label(), tag.color());
    }
}
