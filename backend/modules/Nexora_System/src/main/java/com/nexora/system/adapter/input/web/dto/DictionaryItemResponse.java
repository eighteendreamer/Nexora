package com.nexora.system.adapter.input.web.dto;

import com.nexora.system.domain.model.DictionaryItem;

/**
 * 字典项响应。
 *
 * <p>对应 {@code 04-api-contract.md} §6。带 {@code typeId}：修改与删除字典项时
 * 用例要求同时给出所属类型（仓储没有「按项 id 直查」的方法，且顺带确认该项确实属于
 * 该类型与租户），界面需要它才能发起后续请求。
 *
 * @param id        项标识
 * @param typeId    所属字典类型标识
 * @param code      项编码
 * @param label     展示文案
 * @param value     实际值，可为 {@code null}
 * @param sortOrder 排序
 * @param enabled   是否启用
 */
public record DictionaryItemResponse(
        Long id,
        long typeId,
        String code,
        String label,
        String value,
        int sortOrder,
        boolean enabled) {

    /**
     * 由领域字典项转换。
     *
     * @param item 字典项
     * @return 字典项响应
     */
    public static DictionaryItemResponse from(DictionaryItem item) {
        return new DictionaryItemResponse(
                item.id(),
                item.typeId(),
                item.code(),
                item.label(),
                item.value(),
                item.sortOrder(),
                item.enabled());
    }
}
