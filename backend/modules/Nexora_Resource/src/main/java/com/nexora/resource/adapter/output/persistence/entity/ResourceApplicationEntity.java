package com.nexora.resource.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 应用实体，对应 {@code infra.resource_application}（{@code V1100}）。
 *
 * <p>⚠️ 本表**没有** {@code link_source} / {@code link_reason} ——
 * 「平台的建议」**不落库**（它是读时现算的纯函数结果，{@code 02-domain-model} §3.1）。
 * <p>因此「用户的决定 vs 平台的推断」是<strong>结构性的</strong>区分：
 * 存下来的 = 用户的决定；算出来的 = 平台的推断。
 */
@Table(value = "resource_application", schema = "infra")
public class ResourceApplicationEntity {


    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 服务器标识 */
    private Long serverId;

    /** 应用身份（compose:<名> / container:<名>） */
    private String appKey;

    /** 展示名 */
    private String displayName;

    /** 用户确认的项目（**非空 ⟺ confirmedAt 非空**） */
    private Long projectId;

    /** 确认人 */
    private String confirmedBy;

    /** 确认时间 */
    private Instant confirmedAt;

    /** 乐观锁版本 */
    private Long version;

    /** 创建时间 */
    private Instant createdAt;

    /** 创建人 */
    private String createdBy;

    /** 更新时间 */
    private Instant updatedAt;

    /** 更新人 */
    private String updatedBy;

    /**
     * 取标识。
     *
     * @return 标识
     */
    public Long getId() {
        return id;
    }

    /**
     * 设标识。
     *
     * @param id 标识
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 取租户标识。
     *
     * @return 租户标识
     */
    public Long getTenantId() {
        return tenantId;
    }

    /**
     * 设租户标识。
     *
     * @param tenantId 租户标识
     */
    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    /**
     * 取服务器标识。
     *
     * @return 服务器标识
     */
    public Long getServerId() {
        return serverId;
    }

    /**
     * 设服务器标识。
     *
     * @param serverId 服务器标识
     */
    public void setServerId(Long serverId) {
        this.serverId = serverId;
    }

    /**
     * 取应用身份（compose:<名> / container:<名>）。
     *
     * @return 应用身份（compose:<名> / container:<名>）
     */
    public String getAppKey() {
        return appKey;
    }

    /**
     * 设应用身份（compose:<名> / container:<名>）。
     *
     * @param appKey 应用身份（compose:<名> / container:<名>）
     */
    public void setAppKey(String appKey) {
        this.appKey = appKey;
    }

    /**
     * 取展示名。
     *
     * @return 展示名
     */
    public String getDisplayName() {
        return displayName;
    }

    /**
     * 设展示名。
     *
     * @param displayName 展示名
     */
    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    /**
     * 取用户确认的项目（**非空 ⟺ confirmedAt 非空**）。
     *
     * @return 用户确认的项目（**非空 ⟺ confirmedAt 非空**）
     */
    public Long getProjectId() {
        return projectId;
    }

    /**
     * 设用户确认的项目（**非空 ⟺ confirmedAt 非空**）。
     *
     * @param projectId 用户确认的项目（**非空 ⟺ confirmedAt 非空**）
     */
    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    /**
     * 取确认人。
     *
     * @return 确认人
     */
    public String getConfirmedBy() {
        return confirmedBy;
    }

    /**
     * 设确认人。
     *
     * @param confirmedBy 确认人
     */
    public void setConfirmedBy(String confirmedBy) {
        this.confirmedBy = confirmedBy;
    }

    /**
     * 取确认时间。
     *
     * @return 确认时间
     */
    public Instant getConfirmedAt() {
        return confirmedAt;
    }

    /**
     * 设确认时间。
     *
     * @param confirmedAt 确认时间
     */
    public void setConfirmedAt(Instant confirmedAt) {
        this.confirmedAt = confirmedAt;
    }

    /**
     * 取乐观锁版本。
     *
     * @return 乐观锁版本
     */
    public Long getVersion() {
        return version;
    }

    /**
     * 设乐观锁版本。
     *
     * @param version 乐观锁版本
     */
    public void setVersion(Long version) {
        this.version = version;
    }

    /**
     * 取创建时间。
     *
     * @return 创建时间
     */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /**
     * 设创建时间。
     *
     * @param createdAt 创建时间
     */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    /**
     * 取创建人。
     *
     * @return 创建人
     */
    public String getCreatedBy() {
        return createdBy;
    }

    /**
     * 设创建人。
     *
     * @param createdBy 创建人
     */
    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    /**
     * 取更新时间。
     *
     * @return 更新时间
     */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /**
     * 设更新时间。
     *
     * @param updatedAt 更新时间
     */
    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    /**
     * 取更新人。
     *
     * @return 更新人
     */
    public String getUpdatedBy() {
        return updatedBy;
    }

    /**
     * 设更新人。
     *
     * @param updatedBy 更新人
     */
    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }
}
