package com.nexora.system.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 功能开关持久化实体，对应 {@code core.sys_feature_flag}。
 *
 * <p>复合主键 {@code (tenant_id, flag_code)}，{@code tenant_id = 0} 为平台默认。
 * 平台级 {@code enabled = false} 是硬关，租户无法覆盖——该语义由
 * {@code ConfigResolver} 实现，本表只存状态。
 */
@Table(value = "sys_feature_flag", schema = "core")
public class FeatureFlagEntity {

    @Id(keyType = KeyType.None)
    private Long tenantId;

    @Id(keyType = KeyType.None)
    private String flagCode;

    private Boolean enabled;

    private String description;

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

    public String getFlagCode() {
        return flagCode;
    }

    public void setFlagCode(String flagCode) {
        this.flagCode = flagCode;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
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
