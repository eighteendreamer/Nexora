package com.nexora.system.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import java.util.Objects;

/**
 * 自定义字段定义（租户级扩展机制）。
 *
 * <p><strong>只提供机制，不校验业务语义</strong>：{@code entityType} 由业务模块约定
 * （如 {@code project} / {@code server}），本模块不感知哪个模块在用——要感知就得了解
 * 所有业务模型，模块边界会彻底破裂。
 *
 * @param id           标识
 * @param tenantId     租户标识
 * @param entityType   挂载的业务对象类型
 * @param code         字段编码
 * @param label        展示名
 * @param fieldType    字段类型
 * @param required     是否必填
 * @param defaultValue 默认值，可空
 * @param options      选项（select / multi_select 的 JSON），可空
 * @param validation   校验规则（JSON），可空
 * @param sortOrder    排序
 * @param enabled      是否启用
 */
public record CustomFieldDefinition(
        Long id,
        long tenantId,
        String entityType,
        CustomFieldCode code,
        String label,
        FieldType fieldType,
        boolean required,
        String defaultValue,
        String options,
        String validation,
        int sortOrder,
        boolean enabled) {

    public CustomFieldDefinition {
        Objects.requireNonNull(code, "字段编码不能为空");
        Objects.requireNonNull(fieldType, "字段类型不能为空");
        if (entityType == null || entityType.isBlank()) {
            throw new NexoraException(SystemErrorCode.CONFIG_VALUE_INVALID, "业务对象类型不能为空");
        }
        if (label == null || label.isBlank()) {
            throw new NexoraException(SystemErrorCode.CONFIG_VALUE_INVALID, "字段展示名不能为空");
        }
        // 写入时校验默认值能否被声明类型解析：读时校验意味着错误在运行期才暴露
        fieldType.assertParsable(defaultValue);
        // 选项类字段必须给选项，否则界面渲染不出可选项
        if ((fieldType == FieldType.SELECT || fieldType == FieldType.MULTI_SELECT)
                && (options == null || options.isBlank())) {
            throw new NexoraException(
                    SystemErrorCode.CONFIG_VALUE_INVALID,
                    "单选 / 多选字段必须提供选项，字段：" + code.value());
        }
    }

    /**
     * 构造字段定义。
     *
     * @param id           标识
     * @param tenantId     租户标识
     * @param entityType   业务对象类型
     * @param code         字段编码
     * @param label        展示名
     * @param fieldType    字段类型
     * @param required     是否必填
     * @param defaultValue 默认值
     * @param options      选项
     * @param validation   校验规则
     * @param sortOrder    排序
     * @param enabled      是否启用
     * @return 字段定义
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static CustomFieldDefinition of(
            Long id,
            long tenantId,
            String entityType,
            CustomFieldCode code,
            String label,
            FieldType fieldType,
            boolean required,
            String defaultValue,
            String options,
            String validation,
            int sortOrder,
            boolean enabled) {
        return new CustomFieldDefinition(
                id,
                tenantId,
                entityType,
                code,
                label,
                fieldType,
                required,
                defaultValue,
                options,
                validation,
                sortOrder,
                enabled);
    }

    /**
     * 校验取值是否可被本字段接受（只校验格式）。
     *
     * @param value 取值
     * @throws NexoraException 格式不合法时
     */
    public void assertValueAcceptable(String value) {
        if (required && (value == null || value.isBlank())) {
            throw new NexoraException(
                    SystemErrorCode.CUSTOM_FIELD_VALUE_INVALID,
                    "字段 " + code.value() + " 为必填，不能为空");
        }
        fieldType.assertParsable(value);
    }
}
