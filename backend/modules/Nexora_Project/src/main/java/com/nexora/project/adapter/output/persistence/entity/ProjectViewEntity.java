package com.nexora.project.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.project.adapter.output.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * 项目视图持久化实体，对应 {@code project.project_view}。
 *
 * <p><strong>{@code filter_json} 是 {@code jsonb}，必须显式指定
 * {@link JsonbStringTypeHandler}</strong>：MyBatis 默认的 {@code StringTypeHandler}
 * 用 {@code setString} 绑定参数，PostgreSQL 会把它声明成 {@code varchar}，
 * 而 {@code varchar} 不能隐式转 {@code jsonb}——不指定的话，保存带筛选条件的视图
 * 会直接失败：{@code column "filter_json" is of type jsonb but expression is of type
 * character varying}。这类错误只在真实数据库上出现，内存桩与单测都发现不了
 * （M04 的 {@code options} 列踩过同一个坑）。
 *
 * <p>字段名 {@code filterJson} 经 camelToUnderline 得到 {@code filter_json}，
 * 与列名一致；<strong>不能</strong>因为领域层叫 {@code filter} 就把字段命名成
 * {@code filter}——那会写到不存在的 {@code filter} 列上。
 */
@Table(value = "project_view", schema = "project")
public class ProjectViewEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long tenantId;

    private Long projectId;

    private String name;

    /** {@code LIST} / {@code BOARD} / {@code CALENDAR} / {@code TIMELINE} / {@code TABLE}。 */
    private String layout;

    /**
     * 视图筛选条件，保持 JSON 文本形态、后端不解析（决策 D30）。
     *
     * <p>可空；非空时必须是合法 JSON（由领域层的
     * {@link com.nexora.project.domain.model.ViewFilter} 保证）。
     */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String filterJson;

    private String groupBy;

    private String sortSpec;

    private Boolean shared;

    /** 创建者标识，库层要求非空白（私有视图的可见性依据）。 */
    private String ownerId;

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

    public String getLayout() {
        return layout;
    }

    public void setLayout(String layout) {
        this.layout = layout;
    }

    public String getFilterJson() {
        return filterJson;
    }

    public void setFilterJson(String filterJson) {
        this.filterJson = filterJson;
    }

    public String getGroupBy() {
        return groupBy;
    }

    public void setGroupBy(String groupBy) {
        this.groupBy = groupBy;
    }

    public String getSortSpec() {
        return sortSpec;
    }

    public void setSortSpec(String sortSpec) {
        this.sortSpec = sortSpec;
    }

    public Boolean getShared() {
        return shared;
    }

    public void setShared(Boolean shared) {
        this.shared = shared;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(String ownerId) {
        this.ownerId = ownerId;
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
