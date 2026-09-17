package com.nexora.system.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 创建自定义标签定义请求。
 *
 * <p>对应 {@code 04-api-contract.md} §8。<strong>第一阶段只提供定义管理</strong>，
 * 不做「谁打了哪个标签」的关联（决策 D17）。
 *
 * <p>该表按 {@code (tenantId, entityType, code)} 做幂等覆盖：同编码再次提交是
 * 「改展示名 / 改颜色」，不会新增第二条。
 *
 * @param entityType 业务对象类型（如 {@code requirement}）
 * @param code       标签编码，同一业务对象类型内唯一
 * @param label      展示名
 * @param color      颜色（十六进制，如 {@code #1677ff}），可为 {@code null}
 */
public record CreateCustomTagRequest(
        @NotBlank(message = "业务对象类型不能为空")
        @Size(max = 64, message = "业务对象类型不能超过 64 个字符")
        String entityType,
        @NotBlank(message = "标签编码不能为空")
        @Size(max = 64, message = "标签编码不能超过 64 个字符")
        String code,
        @NotBlank(message = "标签展示名不能为空")
        @Size(max = 64, message = "标签展示名不能超过 64 个字符")
        String label,
        @Pattern(regexp = "^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})$", message = "颜色必须是十六进制色值")
        String color) {
}
