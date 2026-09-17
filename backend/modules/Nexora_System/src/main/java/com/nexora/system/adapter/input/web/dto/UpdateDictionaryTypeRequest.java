package com.nexora.system.adapter.input.web.dto;

import jakarta.validation.constraints.Size;

/**
 * 修改字典类型请求（部分更新）。
 *
 * <p>对应 {@code 04-api-contract.md} §6。**编码不在请求里**：它是各模块引用下拉项的
 * 稳定标识，改了会让引用方取不到值。内置标记同样不可改。
 *
 * @param name        新名称，{@code null} 表示不修改
 * @param description 新说明，{@code null} 表示不修改
 */
public record UpdateDictionaryTypeRequest(
        @Size(max = 64, message = "字典名称不能超过 64 个字符") String name,
        @Size(max = 512, message = "说明不能超过 512 个字符") String description) {
}
