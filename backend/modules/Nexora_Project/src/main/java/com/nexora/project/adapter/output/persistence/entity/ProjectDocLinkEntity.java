package com.nexora.project.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 项目文档链接持久化实体，对应 {@code project.project_doc_link}。
 *
 * <p>{@code url} 存的是 {@link com.nexora.project.domain.model.DocLinkUrl} 的原始文本
 * （不做归一——URL 的大小写敏感部分必须原样保留）。协议白名单由领域值对象在构造时
 * 校验、库层 {@code ck_project_doc_link_url_scheme} 兜底，本层不重复校验。
 */
@Table(value = "project_doc_link", schema = "project")
public class ProjectDocLinkEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long tenantId;

    private Long projectId;

    private String title;

    /** 外部链接，协议限 {@code http} / {@code https}。 */
    private String url;

    private Integer sortOrder;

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

    public Long getProjectId() {
        return projectId;
    }

    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public Integer getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(Integer sortOrder) {
        this.sortOrder = sortOrder;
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
