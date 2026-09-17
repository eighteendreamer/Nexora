package com.nexora.system.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 创建自定义状态定义请求。
 *
 * <p>对应 {@code 04-api-contract.md} §8。<strong>第一阶段只存定义，不做流转引擎</strong>
 * （决策 D17）：流转合法性依赖每个业务对象自己的规则（谁能从「待评审」改到「已通过」），
 * 放进通用模块会变成业务逻辑的垃圾场。
 *
 * <p>该表按 {@code (tenantId, entityType, code)} 做幂等覆盖：同编码再次提交是
 * 「改展示名 / 改颜色」，不会新增第二条。
 *
 * @param entityType 业务对象类型（如 {@code requirement}）
 * @param code       状态编码，同一业务对象类型内唯一
 * @param label      展示名
 * @param color      颜色（十六进制，如 {@code #1677ff}），可为 {@code null}
 * @param initial    是否初始状态
 * @param finalState 是否终态
 * @param sortOrder  排序
 */
public record CreateCustomStatusRequest(
        @NotBlank(message = "业务对象类型不能为空")
        @Size(max = 64, message = "业务对象类型不能超过 64 个字符")
        String entityType,
        @NotBlank(message = "状态编码不能为空")
        @Size(max = 64, message = "状态编码不能超过 64 个字符")
        String code,
        @NotBlank(message = "状态展示名不能为空")
        @Size(max = 64, message = "状态展示名不能超过 64 个字符")
        String label,
        @Pattern(regexp = "^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})$", message = "颜色必须是十六进制色值")
        String color,
        @NotNull(message = "必须显式声明是否为初始状态") Boolean initial,
        @NotNull(message = "必须显式声明是否为终态") Boolean finalState,
        @NotNull(message = "必须显式声明排序号") Integer sortOrder) {
}
