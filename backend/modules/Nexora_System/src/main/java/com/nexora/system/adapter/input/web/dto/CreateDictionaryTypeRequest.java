package com.nexora.system.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 创建字典类型请求。
 *
 * <p>对应 {@code 04-api-contract.md} §6。**不含 {@code builtIn}**：内置类型由迁移脚本
 * 注入，界面不该有能力把自建类型伪装成内置——内置类型不可删除，伪装等于绕开删除保护。
 *
 * <p>编码格式在 DTO 与 {@code DictionaryCode} 中各校验一次：领域侧兜底，DTO 侧给出
 * 明确的「编码格式不合法」而不是一条语义错位的错误码。
 *
 * @param code        字典编码，租户内唯一且创建后不可变（大写蛇形，如 {@code PROJECT_STATUS}）
 * @param name        字典名称
 * @param description 说明，可为 {@code null}
 */
public record CreateDictionaryTypeRequest(
        @NotBlank(message = "字典编码不能为空")
        @Pattern(
                regexp = "^[A-Z][A-Z0-9_]{1,63}$",
                message = "字典编码必须大写字母开头、由大写字母数字与下划线组成")
        String code,
        @NotBlank(message = "字典名称不能为空")
        @Size(max = 64, message = "字典名称不能超过 64 个字符")
        String name,
        @Size(max = 512, message = "说明不能超过 512 个字符") String description) {
}
