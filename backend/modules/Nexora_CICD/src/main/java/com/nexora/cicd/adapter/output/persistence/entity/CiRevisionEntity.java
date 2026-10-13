package com.nexora.cicd.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/** 定义修订持久化实体，对应 {@code devops.ci_pipeline_revision}（{@code V1400}，append-only）。 */
@Table(value = "ci_pipeline_revision", schema = "devops")
public class CiRevisionEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 流水线 */
    private Long pipelineId;

    /** 修订号（≥ 1） */
    private Integer revisionNo;

    /** 当时的 YAML 原文 */
    private String yamlText;

    /** 操作者 */
    private String createdBy;

    /** 时间 */
    private Instant createdAt;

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

    /** @return 流水线 */
    public Long getPipelineId() {
        return pipelineId;
    }

    /** @param pipelineId 流水线 */
    public void setPipelineId(Long pipelineId) {
        this.pipelineId = pipelineId;
    }

    /** @return 修订号 */
    public Integer getRevisionNo() {
        return revisionNo;
    }

    /** @param revisionNo 修订号 */
    public void setRevisionNo(Integer revisionNo) {
        this.revisionNo = revisionNo;
    }

    /** @return YAML 原文 */
    public String getYamlText() {
        return yamlText;
    }

    /** @param yamlText YAML 原文 */
    public void setYamlText(String yamlText) {
        this.yamlText = yamlText;
    }

    /** @return 操作者 */
    public String getCreatedBy() {
        return createdBy;
    }

    /** @param createdBy 操作者 */
    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    /** @return 时间 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 时间 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
