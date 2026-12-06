package com.nexora.monitor.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.StringArrayTypeHandler;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * 告警规则持久化实体，对应 {@code observability.alert_rule}（{@code V1200}）。
 *
 * <h2>⚠️⚠️ {@code channels} 必须显式指定 {@link StringArrayTypeHandler}</h2>
 * <p>它是 PostgreSQL <strong>原生数组列</strong>（{@code varchar(16)[]}）。
 * MyBatis 默认的 {@code StringTypeHandler} 用 {@code setString} 绑定 →
 * PG 报 {@code column "channels" is of type character varying[] but expression is of
 * type character varying}。
 * ⚠️ 这类错误<strong>只在真实数据库上出现</strong>，内存桩与单测都发现不了。
 *
 * <p>⚠️ 处理器<strong>来自 Core</strong>（{@code com.nexora.core.common.persistence}）——
 * 它 2026-10-12 从 M20 上提（{@code ROADMAP} §5.5 的 <strong>TD-13</strong>）。
 * <strong>不要再写第二份。</strong>
 *
 * <h2>⚠️ 条件字段可空，但「恰好匹配」由库层 CHECK 与领域层<u>各守一道</u></h2>
 * <p>{@code ck_rule_source_fields} 保证 {@code METRIC} ⇔ 有 {@code metricKind}/
 * {@code comparator}/{@code threshold} 且<strong>没有</strong> {@code probeId}。
 * ⚠️ 但<strong>渠道「无重复」库层守不了</strong>（PG 不允许 CHECK 里写子查询）→
 * 由 {@code AlertRule} 的构造器守。
 */
@Table(value = "alert_rule", schema = "observability")
public class AlertRuleEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 规则名（租户内唯一） */
    private String name;

    /** 触发来源（{@code AlertSource.name()}） */
    private String source;

    /** 指标（仅 {@code METRIC}） */
    private String metricKind;

    /** 比较符（仅 {@code METRIC}） */
    private String comparator;

    /** 阈值（仅 {@code METRIC}） */
    private BigDecimal threshold;

    /** 探测项（仅 {@code PROBE}） */
    private Long probeId;

    /** 指定生效服务器（仅 {@code METRIC} 可选；null = 全部服务器） */
    private Long serverId;

    /** Runbook 应急处置链接 */
    private String runbookUrl;

    /** 连续 N 次满足才触发 */
    private Integer consecutiveBreaches;

    /** 级别（{@code AlertSeverity.name()}） */
    private String severity;

    /** 沉默期（分钟） */
    private Integer silenceMinutes;

    /** 通知渠道（⚠️ 原生数组列，必须指定类型处理器） */
    @Column(typeHandler = StringArrayTypeHandler.class)
    private String[] channels;

    /** 是否启用 */
    private Boolean enabled;

    /** 乐观锁版本 */
    private Long version;

    /** 创建人 */
    private String createdBy;

    /** 创建时刻 */
    private Instant createdAt;

    /** 更新人 */
    private String updatedBy;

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

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getMetricKind() {
        return metricKind;
    }

    public void setMetricKind(String metricKind) {
        this.metricKind = metricKind;
    }

    public String getComparator() {
        return comparator;
    }

    public void setComparator(String comparator) {
        this.comparator = comparator;
    }

    public BigDecimal getThreshold() {
        return threshold;
    }

    public void setThreshold(BigDecimal threshold) {
        this.threshold = threshold;
    }

    public Long getProbeId() {
        return probeId;
    }

    public void setProbeId(Long probeId) {
        this.probeId = probeId;
    }

    public Long getServerId() {
        return serverId;
    }

    public void setServerId(Long serverId) {
        this.serverId = serverId;
    }

    public String getRunbookUrl() {
        return runbookUrl;
    }

    public void setRunbookUrl(String runbookUrl) {
        this.runbookUrl = runbookUrl;
    }

    public Integer getConsecutiveBreaches() {
        return consecutiveBreaches;
    }

    public void setConsecutiveBreaches(Integer consecutiveBreaches) {
        this.consecutiveBreaches = consecutiveBreaches;
    }

    public String getSeverity() {
        return severity;
    }

    public void setSeverity(String severity) {
        this.severity = severity;
    }

    public Integer getSilenceMinutes() {
        return silenceMinutes;
    }

    public void setSilenceMinutes(Integer silenceMinutes) {
        this.silenceMinutes = silenceMinutes;
    }

    public String[] getChannels() {
        return channels == null ? null : channels.clone();
    }

    public void setChannels(String[] channels) {
        this.channels = channels == null ? null : channels.clone();
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
