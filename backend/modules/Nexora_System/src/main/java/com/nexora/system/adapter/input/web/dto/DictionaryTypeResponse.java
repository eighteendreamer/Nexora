package com.nexora.system.adapter.input.web.dto;

import com.nexora.system.domain.model.DictionaryType;

/**
 * 字典类型响应。
 *
 * <p>对应 {@code 04-api-contract.md} §6。{@code builtIn} 必须返回：内置类型不可删除，
 * 界面据此决定是否渲染删除按钮——否则管理员点了才发现被拒。
 *
 * @param id          类型标识
 * @param code        字典编码
 * @param name        字典名称
 * @param description 说明，可为 {@code null}
 * @param builtIn     是否内置（内置类型不可删除）
 */
public record DictionaryTypeResponse(
        Long id, String code, String name, String description, boolean builtIn) {

    /**
     * 由领域字典类型转换。
     *
     * @param type 字典类型
     * @return 字典类型响应
     */
    public static DictionaryTypeResponse from(DictionaryType type) {
        return new DictionaryTypeResponse(
                type.id(), type.code().value(), type.name(), type.description(), type.builtIn());
    }
}
