package com.nexora.system.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.system.adapter.output.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * 主题持久化实体，对应 {@code core.sys_theme}。
 *
 * <p>复合主键 {@code (tenant_id, theme_code)}。
 *
 * <p>{@code variables} 是 {@code jsonb}，映射为 {@code String}：主题变量经白名单校验后
 * 整体透传给前端，领域层不需要按列查询它，引入 JSON 类型转换只会多一层无收益的映射。
 *
 * <p><strong>{@code variables} 必须显式指定 {@link JsonbStringTypeHandler}</strong>：
 * MyBatis 默认的 {@code StringTypeHandler} 会把参数声明成 {@code varchar}，
 * 而 PostgreSQL 不允许 {@code varchar} 隐式转 {@code jsonb}，写入会直接报
 * 「column "variables" is of type jsonb but expression is of type character varying」。
 */
@Table(value = "sys_theme", schema = "core")
public class ThemeEntity {

    @Id(keyType = KeyType.None)
    private Long tenantId;

    @Id(keyType = KeyType.None)
    private String themeCode;

    private String name;

    /** 主题变量 JSON 对象，仅允许白名单内的键，由领域层校验。 */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String variables;

    private Boolean isDefault;

    private Instant createdAt;

    private String createdBy;

    private Instant updatedAt;

    private String updatedBy;

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public String getThemeCode() {
        return themeCode;
    }

    public void setThemeCode(String themeCode) {
        this.themeCode = themeCode;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getVariables() {
        return variables;
    }

    public void setVariables(String variables) {
        this.variables = variables;
    }

    public Boolean getIsDefault() {
        return isDefault;
    }

    public void setIsDefault(Boolean isDefault) {
        this.isDefault = isDefault;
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
