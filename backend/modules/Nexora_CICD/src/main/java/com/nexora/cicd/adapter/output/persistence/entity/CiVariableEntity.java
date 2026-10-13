package com.nexora.cicd.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/** 变量持久化实体，对应 {@code devops.ci_variable}（{@code V1400} —— 硬删）。 */
@Table(value = "ci_variable", schema = "devops")
public class CiVariableEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 作用域（可空 = 租户级） */
    private Long pipelineId;

    /** 键名（形状 CHECK ^[A-Z][A-Z0-9_]{0,63}$） */
    private String variableKey;

    /** 值（明文；库层 CHECK 拒换行/NUL + ≤4KB） */
    private String variableValue;

    /** 乐观锁版本 */
    private Long version;

    /** 创建人 */
    private String createdBy;

    /** 创建时间 */
    private Instant createdAt;

    /** 更新人 */
    private String updatedBy;

    /** 更新时间 */
    private Instant updatedAt;

    /** @return 标识 */
    public Long getId() {
        return id;
    }

    /** @param id 标识 */
    public void setId(Long id) {
        this.id = id;
    }

    /** @return 租户 */
    public Long getTenantId() {
        return tenantId;
    }

    /** @param tenantId 租户 */
    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    /** @return 作用域 */
    public Long getPipelineId() {
        return pipelineId;
    }

    /** @param pipelineId 作用域 */
    public void setPipelineId(Long pipelineId) {
        this.pipelineId = pipelineId;
    }

    /** @return 键名 */
    public String getVariableKey() {
        return variableKey;
    }

    /** @param variableKey 键名 */
    public void setVariableKey(String variableKey) {
        this.variableKey = variableKey;
    }

    /** @return 值 */
    public String getVariableValue() {
        return variableValue;
    }

    /** @param variableValue 值 */
    public void setVariableValue(String variableValue) {
        this.variableValue = variableValue;
    }

    /** @return 版本 */
    public Long getVersion() {
        return version;
    }

    /** @param version 版本 */
    public void setVersion(Long version) {
        this.version = version;
    }

    /** @return 创建人 */
    public String getCreatedBy() {
        return createdBy;
    }

    /** @param createdBy 创建人 */
    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    /** @return 创建时间 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 创建时间 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    /** @return 更新人 */
    public String getUpdatedBy() {
        return updatedBy;
    }

    /** @param updatedBy 更新人 */
    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

    /** @return 更新时间 */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** @param updatedAt 更新时间 */
    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
