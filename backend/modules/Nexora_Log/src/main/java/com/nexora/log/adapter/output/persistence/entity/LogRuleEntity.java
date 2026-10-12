package com.nexora.log.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.StringArrayTypeHandler;
import java.time.Instant;

/**
 * 日志规则持久化实体，对应 {@code observability.log_rule}（{@code V1300}）。
 *
 * <h2>⚠️⚠️ {@code channels} 必须显式指定 {@link StringArrayTypeHandler}</h2>
 * <p>它是 PostgreSQL <strong>原生数组列</strong>（{@code varchar(16)[]}）。
 * MyBatis 默认用 {@code setString} 绑定 → PG 报
 * {@code column "channels" is of type character varying[] but expression is of type …}。
 * ⚠️ 这类错误<strong>只在真实数据库上出现</strong>，内存桩与单测发现不了。
 * <p>⚠️ 处理器<strong>来自 Core</strong>（TD-13 上提的那一份）——<strong>不要再写第二份</strong>。
 *
 * <h2>⚠️ {@code pattern} 可空（VOLUME 时必须为 NULL）</h2>
 * <p>更新时用 {@code ignoreNulls = false} —— 否则「从 KEYWORD 改成 VOLUME」时
 * 旧 pattern 留在库里，被 {@code ck_log_rule_shape} 拒掉（错误离原因很远）。
 */
@Table(value = "log_rule", schema = "observability")
public class LogRuleEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 规则名（租户内唯一） */
    private String name;

    /** 盯的源 */
    private Long sourceId;

    /** 条件类型（{@code ConditionKind.name()}） */
    private String conditionKind;

    /** 匹配模式（VOLUME 时为 NULL） */
    private String pattern;

    /** 回看窗口（秒） */
    private Integer windowSeconds;

    /** 阈值 */
    private Integer threshold;

    /** 级别（{@code AlertSeverity.name()}） */
    private String severity;

    /** 冷却（分钟） */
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

    /** @return 标识 */
    public Long getId() {
        return id;
    }

    /** @param id 标识 */
    public void setId(Long id) {
        this.id = id;
    }

    /** @return 租户标识 */
    public Long getTenantId() {
        return tenantId;
    }

    /** @param tenantId 租户标识 */
    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    /** @return 规则名 */
    public String getName() {
        return name;
    }

    /** @param name 规则名 */
    public void setName(String name) {
        this.name = name;
    }

    /** @return 源标识 */
    public Long getSourceId() {
        return sourceId;
    }

    /** @param sourceId 源标识 */
    public void setSourceId(Long sourceId) {
        this.sourceId = sourceId;
    }

    /** @return 条件类型 */
    public String getConditionKind() {
        return conditionKind;
    }

    /** @param conditionKind 条件类型 */
    public void setConditionKind(String conditionKind) {
        this.conditionKind = conditionKind;
    }

    /** @return 匹配模式 */
    public String getPattern() {
        return pattern;
    }

    /** @param pattern 匹配模式 */
    public void setPattern(String pattern) {
        this.pattern = pattern;
    }

    /** @return 回看窗口（秒） */
    public Integer getWindowSeconds() {
        return windowSeconds;
    }

    /** @param windowSeconds 回看窗口（秒） */
    public void setWindowSeconds(Integer windowSeconds) {
        this.windowSeconds = windowSeconds;
    }

    /** @return 阈值 */
    public Integer getThreshold() {
        return threshold;
    }

    /** @param threshold 阈值 */
    public void setThreshold(Integer threshold) {
        this.threshold = threshold;
    }

    /** @return 级别 */
    public String getSeverity() {
        return severity;
    }

    /** @param severity 级别 */
    public void setSeverity(String severity) {
        this.severity = severity;
    }

    /** @return 冷却（分钟） */
    public Integer getSilenceMinutes() {
        return silenceMinutes;
    }

    /** @param silenceMinutes 冷却（分钟） */
    public void setSilenceMinutes(Integer silenceMinutes) {
        this.silenceMinutes = silenceMinutes;
    }

    /** @return 通知渠道 */
    public String[] getChannels() {
        return channels;
    }

    /** @param channels 通知渠道 */
    public void setChannels(String[] channels) {
        this.channels = channels;
    }

    /** @return 是否启用 */
    public Boolean getEnabled() {
        return enabled;
    }

    /** @param enabled 是否启用 */
    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    /** @return 乐观锁版本 */
    public Long getVersion() {
        return version;
    }

    /** @param version 乐观锁版本 */
    public void setVersion(Long version) {
        this.version = version;
    }

    /** @return 创建人 */
    public String getCreatedBy() {
        return createdBy;
    }

    /** @param createdBy 创建人 */
    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    /** @return 创建时刻 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 创建时刻 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    /** @return 更新人 */
    public String getUpdatedBy() {
        return updatedBy;
    }

    /** @param updatedBy 更新人 */
    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

    /** @return 更新时刻 */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** @param updatedAt 更新时刻 */
    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
