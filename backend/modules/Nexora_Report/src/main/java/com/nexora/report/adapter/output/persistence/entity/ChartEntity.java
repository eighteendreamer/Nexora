package com.nexora.report.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * 图表持久化实体，对应 {@code data.chart}（{@code V1800}）。
 * <p>⚠️ {@code groupBy} / {@code metrics} / {@code options} 是 <b>jsonb</b>。
 */
@Table(value = "chart", schema = "data")
public class ChartEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 名称（租户内唯一） */
    private String name;

    /** 描述（可空） */
    private String description;

    /** 数据集（同模块内 FK） */
    private Long datasetId;

    /** 图表类型（8 种） */
    private String chartType;

    /** 维度列（jsonb 数组） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String groupBy;

    /** 度量（jsonb 数组） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String metrics;

    /** 选项（jsonb 对象） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String options;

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

    /** @return 名称（租户内唯一） */
    public String getName() {
        return name;
    }

    /** @param name 名称（租户内唯一） */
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

    /** @return 数据集（同模块内 FK） */
    public Long getDatasetId() {
        return datasetId;
    }

    /** @param datasetId 数据集（同模块内 FK） */
    public void setDatasetId(Long datasetId) {
        this.datasetId = datasetId;
    }

    /** @return 图表类型（8 种） */
    public String getChartType() {
        return chartType;
    }

    /** @param chartType 图表类型（8 种） */
    public void setChartType(String chartType) {
        this.chartType = chartType;
    }

    /** @return 维度列（jsonb 数组） */
    public String getGroupBy() {
        return groupBy;
    }

    /** @param groupBy 维度列（jsonb 数组） */
    public void setGroupBy(String groupBy) {
        this.groupBy = groupBy;
    }

    /** @return 度量（jsonb 数组） */
    public String getMetrics() {
        return metrics;
    }

    /** @param metrics 度量（jsonb 数组） */
    public void setMetrics(String metrics) {
        this.metrics = metrics;
    }

    /** @return 选项（jsonb 对象） */
    public String getOptions() {
        return options;
    }

    /** @param options 选项（jsonb 对象） */
    public void setOptions(String options) {
        this.options = options;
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
