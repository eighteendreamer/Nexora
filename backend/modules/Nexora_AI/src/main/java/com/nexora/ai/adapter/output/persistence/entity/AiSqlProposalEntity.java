package com.nexora.ai.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/** SQL 提案（{@code platform.ai_sql_proposal}）。 */
@Table(value = "ai_sql_proposal", schema = "platform")
public class AiSqlProposalEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** M17 的连接标识 */
    private Long connectionId;

    /** 自然语言 */
    private String naturalLanguage;

    /** 生成的 SQL */
    private String generatedSql;

    /** 只读校验是否通过 */
    private Boolean validationPassed;

    /** 校验原因 */
    private String validationMessage;

    /** 状态 */
    private String status;

    /** 执行返回行数 */
    private Integer executedRows;

    /** 产生它的调用 */
    private Long invocationId;

    /** 版本 */
    private Long version;

    /** 创建 */
    private Instant createdAt;

    /** 更新 */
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

    /** @return 连接 */
    public Long getConnectionId() {
        return connectionId;
    }

    /** @param connectionId 连接 */
    public void setConnectionId(Long connectionId) {
        this.connectionId = connectionId;
    }

    /** @return 自然语言 */
    public String getNaturalLanguage() {
        return naturalLanguage;
    }

    /** @param naturalLanguage 自然语言 */
    public void setNaturalLanguage(String naturalLanguage) {
        this.naturalLanguage = naturalLanguage;
    }

    /** @return SQL */
    public String getGeneratedSql() {
        return generatedSql;
    }

    /** @param generatedSql SQL */
    public void setGeneratedSql(String generatedSql) {
        this.generatedSql = generatedSql;
    }

    /** @return 校验是否通过 */
    public Boolean getValidationPassed() {
        return validationPassed;
    }

    /** @param validationPassed 校验是否通过 */
    public void setValidationPassed(Boolean validationPassed) {
        this.validationPassed = validationPassed;
    }

    /** @return 校验原因 */
    public String getValidationMessage() {
        return validationMessage;
    }

    /** @param validationMessage 校验原因 */
    public void setValidationMessage(String validationMessage) {
        this.validationMessage = validationMessage;
    }

    /** @return 状态 */
    public String getStatus() {
        return status;
    }

    /** @param status 状态 */
    public void setStatus(String status) {
        this.status = status;
    }

    /** @return 行数 */
    public Integer getExecutedRows() {
        return executedRows;
    }

    /** @param executedRows 行数 */
    public void setExecutedRows(Integer executedRows) {
        this.executedRows = executedRows;
    }

    /** @return 调用 */
    public Long getInvocationId() {
        return invocationId;
    }

    /** @param invocationId 调用 */
    public void setInvocationId(Long invocationId) {
        this.invocationId = invocationId;
    }

    /** @return 版本 */
    public Long getVersion() {
        return version;
    }

    /** @param version 版本 */
    public void setVersion(Long version) {
        this.version = version;
    }

    /** @return 创建 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 创建 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    /** @return 更新 */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** @param updatedAt 更新 */
    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
