package com.nexora.system.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 创建字典项请求。
 *
 * <p>对应 {@code 04-api-contract.md} §6。所属字典类型由<strong>请求路径</strong>给出，
 * 不放在请求体里：{@code typeId} 与租户标识一样属于上下文，不该由请求体自报。
 *
 * <p>{@code sortOrder} 与 {@code enabled} 用装箱类型 + {@code @NotNull}：
 * 漏传时宁可报错，也不接受被静默当作 {@code 0} / {@code false}（契约 §1.2）。
 *
 * @param code      项编码，同一字典类型内唯一且创建后不可变
 * @param label     展示文案
 * @param value     实际值，可为 {@code null}
 * @param sortOrder 排序
 * @param enabled   是否启用
 */
public record CreateDictionaryItemRequest(
        @NotBlank(message = "字典项编码不能为空")
        @Size(max = 64, message = "字典项编码不能超过 64 个字符")
        String code,
        @NotBlank(message = "字典项文案不能为空")
        @Size(max = 64, message = "字典项文案不能超过 64 个字符")
        String label,
        @Size(max = 255, message = "字典项取值不能超过 255 个字符") String value,
        @NotNull(message = "必须显式声明排序号") Integer sortOrder,
        @NotNull(message = "必须显式声明是否启用") Boolean enabled) {
}
