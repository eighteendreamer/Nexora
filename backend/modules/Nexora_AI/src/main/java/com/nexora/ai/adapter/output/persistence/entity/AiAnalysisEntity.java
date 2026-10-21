package com.nexora.ai.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/** 分析结论（{@code platform.ai_analysis}）。 */
@Table(value = "ai_analysis", schema = "platform")
public class AiAnalysisEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 主题 */
    private String subject;

    /** 摘要 */
    private String summary;

    /** 结论列表（jsonb） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String findings;

    /** 产生它的调用 */
    private Long invocationId;

    /** 创建 */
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

    /** @return 主题 */
    public String getSubject() {
        return subject;
    }

    /** @param subject 主题 */
    public void setSubject(String subject) {
        this.subject = subject;
    }

    /** @return 摘要 */
    public String getSummary() {
        return summary;
    }

    /** @param summary 摘要 */
    public void setSummary(String summary) {
        this.summary = summary;
    }

    /** @return 结论列表（JSON 文本） */
    public String getFindings() {
        return findings;
    }

    /** @param findings 结论列表（JSON 文本） */
    public void setFindings(String findings) {
        this.findings = findings;
    }

    /** @return 调用 */
    public Long getInvocationId() {
        return invocationId;
    }

    /** @param invocationId 调用 */
    public void setInvocationId(Long invocationId) {
        this.invocationId = invocationId;
    }

    /** @return 创建 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 创建 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
