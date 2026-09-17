package com.nexora.system.adapter.input.web.dto;

import jakarta.validation.constraints.Size;

/**
 * 修改字典项请求（部分更新）。
 *
 * <p>对应 {@code 04-api-contract.md} §6。项编码不可改：它与类型编码一起构成
 * 各模块引用下拉项的稳定标识。
 *
 * <p>{@code enabled} 必须是 {@link Boolean}：{@code null} 表示「不改」，
 * 用基本类型会把「只想改个文案」变成「顺手把字典项停用」（契约 §1.2）。
 *
 * @param label     新文案，{@code null} 表示不修改
 * @param value     新值，{@code null} 表示不修改
 * @param sortOrder 新排序，{@code null} 表示不修改
 * @param enabled   是否启用，{@code null} 表示不修改
 */
public record UpdateDictionaryItemRequest(
        @Size(max = 64, message = "字典项文案不能超过 64 个字符") String label,
        @Size(max = 255, message = "字典项取值不能超过 255 个字符") String value,
        Integer sortOrder,
        Boolean enabled) {
}
