package com.nexora.system.adapter.input.web.dto;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import com.nexora.system.domain.model.CustomFieldDefinition;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 自定义字段定义响应。
 *
 * <p>对应 {@code 04-api-contract.md} §7。{@code options} 与 {@code validation}
 * 以 JSON 结构返回而不是字符串：创建请求收的就是 JSON（见
 * {@link CreateCustomFieldRequest}），响应再吐一个字符串会让前端必须多一次
 * {@code JSON.parse}，两边形状不一致也最容易在联调时被当成接口 bug。
 *
 * <p>{@code fieldType} 返回小写外部名（如 {@code decimal}），与请求一致。
 *
 * @param id           字段标识
 * @param entityType   挂载的业务对象类型
 * @param code         字段编码
 * @param label        展示名
 * @param fieldType    字段类型（小写名）
 * @param required     是否必填
 * @param defaultValue 默认值，可为 {@code null}
 * @param options      选项，可为 {@code null}
 * @param validation   校验规则，可为 {@code null}
 * @param sortOrder    排序
 * @param enabled      是否启用
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CustomFieldDefinitionResponse(
        Long id,
        String entityType,
        String code,
        String label,
        String fieldType,
        boolean required,
        String defaultValue,
        JsonNode options,
        JsonNode validation,
        int sortOrder,
        boolean enabled) {

    /**
     * 由领域字段定义转换。
     *
     * @param definition 字段定义
     * @param jsonMapper JSON 解析器（把领域里以文本存储的 JSON 片段还原为结构）
     * @return 字段定义响应
     */
    public static CustomFieldDefinitionResponse from(
            CustomFieldDefinition definition, JsonMapper jsonMapper) {
        return new CustomFieldDefinitionResponse(
                definition.id(),
                definition.entityType(),
                definition.code().value(),
                definition.label(),
                definition.fieldType().externalName(),
                definition.required(),
                definition.defaultValue(),
                parseJson(definition.options(), jsonMapper),
                parseJson(definition.validation(), jsonMapper),
                definition.sortOrder(),
                definition.enabled());
    }

    /** 领域以文本存储 JSON，出站时还原为结构；空值原样返回 {@code null}。 */
    private static JsonNode parseJson(String raw, JsonMapper jsonMapper) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return jsonMapper.readTree(raw);
        } catch (JacksonException ex) {
            throw new NexoraException(
                    SystemErrorCode.CUSTOM_FIELD_VALUE_INVALID,
                    "字段定义中的 JSON 片段无法解析：" + raw);
        }
    }
}
