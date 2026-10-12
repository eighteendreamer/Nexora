package com.nexora.monitor.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * 聚合桶持久化实体，对应 {@code observability.metric_rollup}（{@code V1200}）。
 *
 * <h2>⚠️⚠️ {@code dimension} 是 {@code NOT NULL DEFAULT ''}，<u>不是</u>可空</h2>
 * <p>它进唯一索引 {@code uk_rollup} —— PG 里<strong>两个 NULL 互不相等</strong>，
 * 用 NULL 表示「无维度」会让<strong>去重完全失效</strong>
 * （同一个桶能插无数行，而界面上只表现为「曲线在那里略密」）。
 *
 * <h2>⚠️ 三个值列可空 —— 「采不到」不是 0</h2>
 * <p>且 <code>sample_count &gt; 0</code> 而值全 {@code null} 是<strong>合法</strong>的
 * （「采了 N 次但一次也没读到」）—— 库层约束是<strong>单向</strong>的
 * （{@code 03-database-design} §3.1）。
 *
 * <h2>⚠️ 本表没有 jsonb 列</h2>
 * <p>因此<strong>不需要</strong> {@code JsonbStringTypeHandler}。
 */
@Table(value = "metric_rollup", schema = "observability")
public class MetricRollupEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 服务器标识 */
    private Long serverId;

    /** 指标（{@code MetricKind.name()}） */
    private String metricKind;

    /** 档位（{@code Granularity.name()}） */
    private String granularity;

    /** 维度（无维度时是<strong>空串</strong>） */
    private String dimension;

    /** 桶起点 */
    private Instant bucketStart;

    /** 均值，可为 {@code null} */
    private BigDecimal valueAvg;

    /** 最小值，可为 {@code null} */
    private BigDecimal valueMin;

    /** 最大值，可为 {@code null} */
    private BigDecimal valueMax;

    /** 窗口内的样本行数 */
    private Integer sampleCount;

    /** 创建时刻 */
    private Instant createdAt;

    /** 更新时刻 */
    private Instant updatedAt;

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

    public Long getServerId() {
        return serverId;
    }

    public void setServerId(Long serverId) {
        this.serverId = serverId;
    }

    public String getMetricKind() {
        return metricKind;
    }

    public void setMetricKind(String metricKind) {
        this.metricKind = metricKind;
    }

    public String getGranularity() {
        return granularity;
    }

    public void setGranularity(String granularity) {
        this.granularity = granularity;
    }

    public String getDimension() {
        return dimension;
    }

    public void setDimension(String dimension) {
        this.dimension = dimension;
    }

    public Instant getBucketStart() {
        return bucketStart;
    }

    public void setBucketStart(Instant bucketStart) {
        this.bucketStart = bucketStart;
    }

    public BigDecimal getValueAvg() {
        return valueAvg;
    }

    public void setValueAvg(BigDecimal valueAvg) {
        this.valueAvg = valueAvg;
    }

    public BigDecimal getValueMin() {
        return valueMin;
    }

    public void setValueMin(BigDecimal valueMin) {
        this.valueMin = valueMin;
    }

    public BigDecimal getValueMax() {
        return valueMax;
    }

    public void setValueMax(BigDecimal valueMax) {
        this.valueMax = valueMax;
    }

    public Integer getSampleCount() {
        return sampleCount;
    }

    public void setSampleCount(Integer sampleCount) {
        this.sampleCount = sampleCount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
