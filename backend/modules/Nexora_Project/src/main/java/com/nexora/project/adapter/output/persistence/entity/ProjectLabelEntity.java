package com.nexora.project.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 项目标签持久化实体，对应 {@code project.project_label}。
 *
 * <p>{@code code} 存的是 {@link com.nexora.project.domain.model.LabelCode} 的字符串值
 * （小写形态，库层 {@code ck_project_label_code_format} 按同一口径校验）。
 *
 * <p>{@code color} 可为 {@code null}，存十六进制文本 {@code #RRGGBB}
 * （库层 {@code ck_project_label_color_format} 只认十六进制）。
 */
@Table(value = "project_label", schema = "project")
public class ProjectLabelEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long tenantId;

    private Long projectId;

    /** 标签编码，项目内唯一且创建后不可改。 */
    private String code;

    private String name;

    private String color;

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

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getColor() {
        return color;
    }

    public void setColor(String color) {
        this.color = color;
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
