package com.nexora.system.adapter.input.web.dto;

import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/**
 * 修改自定义字段定义请求（部分更新）。
 *
 * <p>对应 {@code 04-api-contract.md} §7。**字段编码与字段类型不在请求里**：
 * 编码是业务模块回填取值的引用键；类型一旦改动，已存取值可能再也解析不回去
 * （比如 {@code string} 改成 {@code number}），而这些值分散在各业务模块的表里，
 * 本模块无法一次性修正。需要换类型就新建一个字段并把取值迁过去。
 *
 * <p>所有字段 {@code null} 一律表示「不修改」，因此 {@code required} / {@code enabled}
 * 必须是 {@link Boolean}（契约 §1.2）。
 *
 * @param label        新展示名，{@code null} 表示不修改
 * @param required     是否必填，{@code null} 表示不修改
 * @param defaultValue 新默认值，{@code null} 表示不修改
 * @param options      新选项（JSON），{@code null} 表示不修改
 * @param validation   新校验规则（JSON），{@code null} 表示不修改
 * @param sortOrder    新排序，{@code null} 表示不修改
 * @param enabled      是否启用，{@code null} 表示不修改
 */
public record UpdateCustomFieldRequest(
        @Size(max = 64, message = "字段展示名不能超过 64 个字符") String label,
        Boolean required,
        @Size(max = 512, message = "默认值不能超过 512 个字符") String defaultValue,
        JsonNode options,
        JsonNode validation,
        Integer sortOrder,
        Boolean enabled) {
}
