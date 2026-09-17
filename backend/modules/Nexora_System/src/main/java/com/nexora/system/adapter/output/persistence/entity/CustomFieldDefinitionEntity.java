package com.nexora.system.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.system.adapter.output.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * 自定义字段定义持久化实体，对应 {@code core.sys_custom_field_definition}。
 *
 * <p>纯租户级扩展：每个租户的业务字段各不相同，本模块只提供机制、不校验业务语义。
 * {@code options} 与 {@code validation} 是 {@code jsonb}，映射为 {@code String}。
 *
 * <p><strong>两个 JSON 列必须显式指定 {@link JsonbStringTypeHandler}</strong>：
 * MyBatis 默认的 {@code StringTypeHandler} 会把参数声明成 {@code varchar}，
 * 而 PostgreSQL 不允许 {@code varchar} 隐式转 {@code jsonb}——不指定的话，
 * 创建带选项的单选 / 多选字段会直接失败：
 * {@code column "options" is of type jsonb but expression is of type character varying}。
 * 这类错误只在真实数据库上出现，内存桩与单测都发现不了。
 */
@Table(value = "sys_custom_field_definition", schema = "core")
public class CustomFieldDefinitionEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long tenantId;

    /** 挂载的业务对象类型（如 {@code project} / {@code server}），由业务模块约定。 */
    private String entityType;

    /** 小写蛇形字段编码，如 {@code budget_amount}。 */
    private String code;

    private String label;

    /** 12 种字段类型的小写名，由数据库 CHECK 约束限定。 */
    private String fieldType;

    private Boolean required;

    private String defaultValue;

    /** 选项（select / multi_select 的 JSON），可空。 */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String options;

    /** 校验规则（JSON），可空。 */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String validation;

    private Integer sortOrder;

    private Boolean enabled;

    private Instant createdAt;

    private String createdBy;

    private Instant updatedAt;

    private String updatedBy;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public String getEntityType() {
        return entityType;
    }

    public void setEntityType(String entityType) {
        this.entityType = entityType;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public String getFieldType() {
        return fieldType;
    }

    public void setFieldType(String fieldType) {
        this.fieldType = fieldType;
    }

    public Boolean getRequired() {
        return required;
    }

    public void setRequired(Boolean required) {
        this.required = required;
    }

    public String getDefaultValue() {
        return defaultValue;
    }

    public void setDefaultValue(String defaultValue) {
        this.defaultValue = defaultValue;
    }

    public String getOptions() {
        return options;
    }

    public void setOptions(String options) {
        this.options = options;
    }

    public String getValidation() {
        return validation;
    }

    public void setValidation(String validation) {
        this.validation = validation;
    }

    public Integer getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(Integer sortOrder) {
        this.sortOrder = sortOrder;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }
}
