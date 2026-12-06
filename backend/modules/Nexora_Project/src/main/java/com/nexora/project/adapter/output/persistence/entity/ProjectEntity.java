package com.nexora.project.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 项目持久化实体，对应 {@code project.project}。
 *
 * <p>列名由 MyBatis-Flex 的 camelToUnderline（默认开启）自动转换，
 * 因此字段名必须与建表脚本的列名逐一对齐。
 *
 * <p><strong>{@code status} 存枚举名而不是 {@code ordinal}</strong>：库层
 * {@code ck_project_status} 按字符串校验，且枚举顺序将来可能调整——
 * 存序号会让「加一个枚举值」变成静默的数据错位。
 *
 * <p><strong>所有可空列都用包装类型</strong>（{@code Long} / {@code Instant}）：
 * 用原始类型会让「没查到」与「值为 0」无法区分，而 {@code lead_employee_id}
 * 在历史数据 / 负责人离职未转移时确实是 {@code NULL}。
 *
 * <p>没有特殊类型列：{@code project} 表里没有 {@code jsonb} / 数组 / {@code inet}。
 */
@Table(value = "project", schema = "project")
public class ProjectEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long tenantId;

    private Long organizationId;

    /** 归一后的编码，格式 {@code ^[A-Z][A-Z0-9]{1,9}$}，租户内唯一且不可变更。 */
    private String code;

    private String name;

    private String description;

    /** {@code ACTIVE} / {@code ARCHIVED}。 */
    private String status;

    private Long leadEmployeeId;

    private LocalDate startDate;

    private LocalDate targetDate;

    private Instant archivedAt;

    private String archivedBy;

    /** 乐观锁版本。递增由 SQL 的 {@code version = version + 1} 完成，不在 Java 里预增。 */
    private Long version;

    private Instant createdAt;

    private String createdBy;

    private Instant updatedAt;

    private String updatedBy;

    private String projectType;

    private String healthStatus;

    private String repoUrl;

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

    public Long getOrganizationId() {
        return organizationId;
    }

    public void setOrganizationId(Long organizationId) {
        this.organizationId = organizationId;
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

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Long getLeadEmployeeId() {
        return leadEmployeeId;
    }

    public void setLeadEmployeeId(Long leadEmployeeId) {
        this.leadEmployeeId = leadEmployeeId;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public void setStartDate(LocalDate startDate) {
        this.startDate = startDate;
    }

    public LocalDate getTargetDate() {
        return targetDate;
    }

    public void setTargetDate(LocalDate targetDate) {
        this.targetDate = targetDate;
    }

    public Instant getArchivedAt() {
        return archivedAt;
    }

    public void setArchivedAt(Instant archivedAt) {
        this.archivedAt = archivedAt;
    }

    public String getArchivedBy() {
        return archivedBy;
    }

    public void setArchivedBy(String archivedBy) {
        this.archivedBy = archivedBy;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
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

    public String getProjectType() {
        return projectType;
    }

    public void setProjectType(String projectType) {
        this.projectType = projectType;
    }

    public String getHealthStatus() {
        return healthStatus;
    }

    public void setHealthStatus(String healthStatus) {
        this.healthStatus = healthStatus;
    }

    public String getRepoUrl() {
        return repoUrl;
    }

    public void setRepoUrl(String repoUrl) {
        this.repoUrl = repoUrl;
    }
}
