package com.nexora.testcase.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 测试套件持久化实体，对应 {@code project.test_suite}（{@code V900__test_container_tables.sql}）。
 *
 * <p><strong>{@code path} 的中间态</strong>：创建走「两步插入」，
 * 第一步写入占位值 {@code /0/}（库层 {@code ck_test_suite_path_format} 允许它），
 * 第二步在同一事务内回填真实路径。因此本实体上的 {@code path} 在写入过程中
 * 会出现两个不同的值，这是刻意的，不是写错。
 *
 * <p><strong>{@code depth} 是 {@code smallint}</strong>，用 {@code Integer} 承载——
 * 库层 {@code ck_test_suite_depth_range} 把它钉在 {@code 0..3}。
 *
 * <p><strong>同名唯一由库层两条约束共同表达</strong>：
 * {@code uk_test_suite_name}（非根：{@code tenant_id + test_project_id + parent_id + name}）
 * 与 {@code uk_test_suite_root_name}（根：{@code parent_id IS NULL} 时的部分唯一索引）。
 * 原因见 {@code V900} 的注释：PostgreSQL 的 {@code UNIQUE} 把 {@code NULL} 视为互不相等，
 * 因此根层级需要一条部分唯一索引。
 *
 * <p><strong>没有特殊类型列</strong>：本表没有 {@code jsonb} / 数组 / {@code inet}。
 */
@Table(value = "test_suite", schema = "project")
public class TestSuiteEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户隔离第一维；库层 {@code ck_test_suite_tenant_positive} 要求正数。 */
    private Long tenantId;

    /** 所属 M06 项目；{@code NOT NULL} 且**不可变**。 */
    private Long projectId;

    /** 所属测试项目；{@code NOT NULL} 且**不可变**。 */
    private Long testProjectId;

    /** 父套件，可为 {@code null}（根套件）。 */
    private Long parentId;

    /** 物化路径，形如 {@code /12/45/}（首尾都有斜杠）。 */
    private String path;

    /** 深度，0-based，根 = 0；库层 {@code ck_test_suite_depth_range} 钉在 {@code 0..3}。 */
    private Integer depth;

    /** 名称，同一父下唯一。 */
    private String name;

    /** 同级排序值（手工维护，不做拖拽；初始值 = 同级最大 + 10）。 */
    private Integer sortOrder;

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

    public Long getTestProjectId() {
        return testProjectId;
    }

    public void setTestProjectId(Long testProjectId) {
        this.testProjectId = testProjectId;
    }

    public Long getParentId() {
        return parentId;
    }

    public void setParentId(Long parentId) {
        this.parentId = parentId;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public Integer getDepth() {
        return depth;
    }

    public void setDepth(Integer depth) {
        this.depth = depth;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Integer getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(Integer sortOrder) {
        this.sortOrder = sortOrder;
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
