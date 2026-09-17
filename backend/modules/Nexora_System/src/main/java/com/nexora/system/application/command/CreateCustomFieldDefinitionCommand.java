package com.nexora.system.application.command;

/**
 * 创建自定义字段定义命令。
 *
 * <p>{@code entityType} 由业务模块约定（如 {@code project}），本模块只存不解释——
 * 一旦要解释就得认识所有业务模型，模块边界会彻底破裂（{@code 02-domain-model.md} §8.2）。
 *
 * @param entityType   挂载的业务对象类型
 * @param code         字段编码，同一业务对象类型内唯一且创建后不可变
 * @param label        展示名
 * @param fieldType    字段类型（小写名，如 {@code decimal}）
 * @param required     是否必填
 * @param defaultValue 默认值，可为 {@code null}
 * @param options      选项（select / multi_select 的 JSON），可为 {@code null}
 * @param validation   校验规则（JSON），可为 {@code null}
 * @param sortOrder    排序
 * @param enabled      是否启用，{@code null} 视为启用
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CreateCustomFieldDefinitionCommand(
        String entityType,
        String code,
        String label,
        String fieldType,
        boolean required,
        String defaultValue,
        String options,
        String validation,
        int sortOrder,
        Boolean enabled) {
}
