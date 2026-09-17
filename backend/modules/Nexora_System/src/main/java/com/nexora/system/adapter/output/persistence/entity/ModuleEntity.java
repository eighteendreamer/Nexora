package com.nexora.system.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 模块注册持久化实体，对应 {@code core.sys_module}。
 *
 * <p><strong>主键是业务短名而非自增 id</strong>：模块短名是代码契约的一部分
 * （{@code core} / {@code iam} 等），用自增 id 做主键会让「同一个模块在不同环境
 * 拿到不同 id」，启停状态无法跨环境对齐。
 */
@Table(value = "sys_module", schema = "core")
public class ModuleEntity {

    /** 模块短名，形如 {@code core}，由数据库 CHECK 约束限定格式。 */
    @Id(keyType = KeyType.None)
    private String moduleName;

    /** 对外名称（Nexora_XXX）。 */
    private String artifact;

    private String displayName;

    private Integer sortOrder;

    private Boolean enabled;

    /** 内置模块不可删除，但可停用；核心模块不可停用由应用层保证。 */
    private Boolean builtIn;

    private Instant createdAt;

    private String createdBy;

    private Instant updatedAt;

    private String updatedBy;

    public String getModuleName() {
        return moduleName;
    }

    public void setModuleName(String moduleName) {
        this.moduleName = moduleName;
    }

    public String getArtifact() {
        return artifact;
    }

    public void setArtifact(String artifact) {
        this.artifact = artifact;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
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

    public Boolean getBuiltIn() {
        return builtIn;
    }

    public void setBuiltIn(Boolean builtIn) {
        this.builtIn = builtIn;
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
