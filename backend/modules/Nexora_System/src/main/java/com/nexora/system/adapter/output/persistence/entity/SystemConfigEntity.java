package com.nexora.system.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 系统参数持久化实体，对应 {@code core.sys_config}。
 *
 * <p><strong>复合主键 {@code (tenant_id, config_key)}</strong>：{@code tenant_id} 放前导列，
 * 「取某租户的全部参数」才是范围扫描；反过来每次都要全表扫描，而配置读取是热路径。
 * 两个主键列都用 {@code @Id(keyType = KeyType.None)} 声明——MyBatis-Flex 支持多主键，
 * 生成的 {@code UPDATE} 会以全部主键列作为条件（{@code CommonsDialectImpl#forUpdateEntity}）。
 */
@Table(value = "sys_config", schema = "core")
public class SystemConfigEntity {

    /** {@code 0} 表示平台默认，租户可覆盖。 */
    @Id(keyType = KeyType.None)
    private Long tenantId;

    /** 点分命名空间的配置键，如 {@code storage.upload.max-size}。 */
    @Id(keyType = KeyType.None)
    private String configKey;

    private String configValue;

    /** {@code STRING} / {@code NUMBER} / {@code BOOLEAN} / {@code JSON}。 */
    private String valueType;

    private String description;

    /** 敏感配置（第三方 Key / SMTP 密码）。库中只存 {@code vault://} 引用。 */
    private Boolean sensitive;

    /** {@code false} 表示只能通过配置文件或环境变量注入（如数据库连接）。 */
    private Boolean editable;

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

    public String getConfigKey() {
        return configKey;
    }

    public void setConfigKey(String configKey) {
        this.configKey = configKey;
    }

    public String getConfigValue() {
        return configValue;
    }

    public void setConfigValue(String configValue) {
        this.configValue = configValue;
    }

    public String getValueType() {
        return valueType;
    }

    public void setValueType(String valueType) {
        this.valueType = valueType;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Boolean getSensitive() {
        return sensitive;
    }

    public void setSensitive(Boolean sensitive) {
        this.sensitive = sensitive;
    }

    public Boolean getEditable() {
        return editable;
    }

    public void setEditable(Boolean editable) {
        this.editable = editable;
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
