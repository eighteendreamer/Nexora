package com.nexora.artifact.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 制品仓库持久化实体，对应 {@code devops.artifact_repository}（{@code V1600}）。
 *
 * <p>⚠️ 本表<b>没有</b> {@code deleted_at}：仓库不可删、只停用（{@code 02} §2.2）——
 * 因此 {@code uk_artifact_repo_name} 是<b>普通</b>唯一索引（不需要部分索引）。
 */
@Table(value = "artifact_repository", schema = "devops")
public class ArtifactRepositoryEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 所属项目（可空） */
    private Long projectId;

    /** 名称（租户内唯一） */
    private String name;

    /** 类型（`OCI` / `FILE`；建时定死） */
    private String kind;

    /** 保留天数（`0` = 永久） */
    private Integer retentionDays;

    /** 描述（可空） */
    private String description;

    /** 启用态（停用后不能登记新制品） */
    private Boolean enabled;

    /** 乐观锁版本 */
    private Long version;

    /** 创建时间 */
    private Instant createdAt;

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

    public Long getProjectId() {
        return projectId;
    }

    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    /** @return 名称 */
    public String getName() {
        return name;
    }

    /** @param name 名称 */
    public void setName(String name) {
        this.name = name;
    }

    /** @return 类型 */
    public String getKind() {
        return kind;
    }

    /** @param kind 类型 */
    public void setKind(String kind) {
        this.kind = kind;
    }

    /** @return 保留天数 */
    public Integer getRetentionDays() {
        return retentionDays;
    }

    /** @param retentionDays 保留天数 */
    public void setRetentionDays(Integer retentionDays) {
        this.retentionDays = retentionDays;
    }

    /** @return 描述 */
    public String getDescription() {
        return description;
    }

    /** @param description 描述 */
    public void setDescription(String description) {
        this.description = description;
    }

    /** @return 启用态 */
    public Boolean getEnabled() {
        return enabled;
    }

    /** @param enabled 启用态 */
    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    /** @return 版本 */
    public Long getVersion() {
        return version;
    }

    /** @param version 版本 */
    public void setVersion(Long version) {
        this.version = version;
    }

    /** @return 创建时间 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 创建时间 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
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
