package com.nexora.report.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * 数据集持久化实体，对应 {@code data.dataset}（{@code V1800}）。
 * <p>⚠️ {@code parameters} / {@code columnsSnapshot} 是 <b>jsonb</b> —— 必须走
 * {@link JsonbStringTypeHandler}（MyBatis 默认的 StringTypeHandler 用 setString 绑定，
 * PG 会声明成 varchar，而 varchar <b>不能隐式转 jsonb</b>）。
 */
@Table(value = "dataset", schema = "data")
public class DatasetEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 名称（租户内唯一，软删后释放） */
    private String name;

    /** 描述（可空） */
    private String description;

    /** M17 的连接 id（⚠️ 不建跨模块外键） */
    private Long connectionId;

    /** 可选所属项目 id（⚠️ 不建跨模块外键） */
    private Long projectId;

    /** 只读 SQL 文本 */
    private String sqlText;

    /** 参数定义（jsonb） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String parameters;

    /** 列快照（jsonb；未校验为 null） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String columnsSnapshot;

    /** 校验时刻（可空） */
    private Instant validatedAt;

    /** 乐观锁版本 */
    private Long version;

    /** 创建时间 */
    private Instant createdAt;

    /** 更新时间 */
    private Instant updatedAt;

    /** 删除时间（可空） */
    private Instant deletedAt;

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

    /** @return 名称（租户内唯一，软删后释放） */
    public String getName() {
        return name;
    }

    /** @param name 名称（租户内唯一，软删后释放） */
    public void setName(String name) {
        this.name = name;
    }

    /** @return 描述（可空） */
    public String getDescription() {
        return description;
    }

    /** @param description 描述（可空） */
    public void setDescription(String description) {
        this.description = description;
    }

    /** @return M17 的连接 id（⚠️ 不建跨模块外键） */
    public Long getConnectionId() {
        return connectionId;
    }

    /** @param connectionId M17 的连接 id（⚠️ 不建跨模块外键） */
    public void setConnectionId(Long connectionId) {
        this.connectionId = connectionId;
    }

    /** @return 可选所属项目 id */
    public Long getProjectId() {
        return projectId;
    }

    /** @param projectId 可选所属项目 id */
    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    /** @return 只读 SQL 文本 */
    public String getSqlText() {
        return sqlText;
    }

    /** @param sqlText 只读 SQL 文本 */
    public void setSqlText(String sqlText) {
        this.sqlText = sqlText;
    }

    /** @return 参数定义（jsonb） */
    public String getParameters() {
        return parameters;
    }

    /** @param parameters 参数定义（jsonb） */
    public void setParameters(String parameters) {
        this.parameters = parameters;
    }

    /** @return 列快照（jsonb；未校验为 null） */
    public String getColumnsSnapshot() {
        return columnsSnapshot;
    }

    /** @param columnsSnapshot 列快照（jsonb；未校验为 null） */
    public void setColumnsSnapshot(String columnsSnapshot) {
        this.columnsSnapshot = columnsSnapshot;
    }

    /** @return 校验时刻（可空） */
    public Instant getValidatedAt() {
        return validatedAt;
    }

    /** @param validatedAt 校验时刻（可空） */
    public void setValidatedAt(Instant validatedAt) {
        this.validatedAt = validatedAt;
    }

    /** @return 乐观锁版本 */
    public Long getVersion() {
        return version;
    }

    /** @param version 乐观锁版本 */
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

    /** @return 删除时间（可空） */
    public Instant getDeletedAt() {
        return deletedAt;
    }

    /** @param deletedAt 删除时间（可空） */
    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }
}
