package com.nexora.testcase.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 测试项目持久化实体，对应 {@code project.test_project}（{@code V900__test_container_tables.sql}）。
 *
 * <p>列名由 MyBatis-Flex 的 camelToUnderline（默认开启）自动转换，因此字段名必须与
 * {@code V900} 的列名逐一对齐。
 *
 * <p><strong>列类型到字段类型的对应</strong>：{@code bigserial} → {@code Long}、
 * {@code timestamptz} → {@code Instant}。可空列一律用包装类型——
 * 用原始类型会让「没查到」与「值为 0」无法区分。
 *
 * <p><strong>{@code status} 存字符串而不是 {@code ordinal}</strong>：库层
 * {@code ck_test_project_status} 按字符串校验，且枚举顺序将来可能调整——
 * 存序号会让「加一个状态值」变成静默的数据错位。
 *
 * <p><strong>没有特殊类型列</strong>：本表没有 {@code jsonb} / 数组 / {@code inet}
 * （{@code 03-database-design.md} §2），因此不需要 {@code TypeHandler}。
 */
@Table(value = "test_project", schema = "project")
public class TestProjectEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户隔离第一维；库层 {@code ck_test_project_tenant_positive} 要求正数。 */
    private Long tenantId;

    /** 所属 M06 项目；{@code NOT NULL} 且**不可变**（换项目 = 换容器）。 */
    private Long projectId;

    /** 名称，同一 {@code (tenant_id, project_id)} 内唯一（{@code uk_test_project_name}）。 */
    private String name;

    /** 描述，可为 {@code null}，≤ 2000 字符。 */
    private String description;

    /** {@code ACTIVE} / {@code ARCHIVED}（**只有两态**，{@code 02-domain-model.md} §4.2）。 */
    private String status;

    /** 乐观锁版本，每次 UPDATE +1。 */
    private Long version;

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
}
