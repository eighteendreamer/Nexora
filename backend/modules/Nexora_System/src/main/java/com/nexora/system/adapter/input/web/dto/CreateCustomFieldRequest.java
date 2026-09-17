package com.nexora.system.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/**
 * 创建自定义字段定义请求。
 *
 * <p>对应 {@code 04-api-contract.md} §7。
 *
 * <p>{@code options} 与 {@code validation} 用 {@link JsonNode} 承载：契约 §7 的示例
 * 把 {@code validation} 写成 JSON 对象（{@code { "min": 0, "max": 100000000 }}），
 * 声明为 {@code String} 会让按文档编写的请求直接 400。写入时转为 JSON 文本
 * （领域与数据库都以文本存储），由 {@code FieldType} 负责类型校验。
 *
 * <p>{@code required} / {@code sortOrder} / {@code enabled} 用装箱类型 + {@code @NotNull}：
 * 漏传时宁可报错，也不接受被静默当作 {@code false} / {@code 0}（契约 §1.2）。
 *
 * @param entityType   挂载的业务对象类型（如 {@code project}），本模块只存不解释
 * @param code         字段编码，同一业务对象类型内唯一且创建后不可变（小写蛇形）
 * @param label        展示名
 * @param fieldType    字段类型（小写名，如 {@code decimal}）
 * @param required     是否必填
 * @param defaultValue 默认值，可为 {@code null}
 * @param options      选项（select / multi_select 必填），可为 {@code null}
 * @param validation   校验规则，可为 {@code null}
 * @param sortOrder    排序
 * @param enabled      是否启用
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CreateCustomFieldRequest(
        @NotBlank(message = "业务对象类型不能为空")
        @Size(max = 64, message = "业务对象类型不能超过 64 个字符")
        String entityType,
        @NotBlank(message = "字段编码不能为空")
        @Pattern(
                regexp = "^[a-z][a-z0-9_]{1,63}$",
                message = "字段编码必须小写字母开头、由小写字母数字与下划线组成")
        String code,
        @NotBlank(message = "字段展示名不能为空")
        @Size(max = 64, message = "字段展示名不能超过 64 个字符")
        String label,
        @NotBlank(message = "字段类型不能为空")
        @Pattern(
                regexp = "string|text|number|decimal|boolean|date|datetime"
                        + "|select|multi_select|user|department|project|server",
                message = "不支持的字段类型")
        String fieldType,
        @NotNull(message = "必须显式声明是否必填") Boolean required,
        @Size(max = 512, message = "默认值不能超过 512 个字符") String defaultValue,
        JsonNode options,
        JsonNode validation,
        @NotNull(message = "必须显式声明排序号") Integer sortOrder,
        @NotNull(message = "必须显式声明是否启用") Boolean enabled) {
}
