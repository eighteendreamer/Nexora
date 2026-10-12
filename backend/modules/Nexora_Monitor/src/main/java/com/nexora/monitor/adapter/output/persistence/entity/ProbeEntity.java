package com.nexora.monitor.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 探测项持久化实体，对应 {@code observability.probe}（{@code V1200}）。
 *
 * <h2>⚠️ {@code server_id} 可空，但唯一索引用的是 {@code COALESCE(server_id, 0)}</h2>
 * <p>{@code TCP}/{@code PORT} 必须有归属服务器，{@code HTTP} 可以没有 ——
 * 而<strong>可空列直接进唯一索引会让去重失效</strong>（PG 里两个 NULL 互不相等），
 * 因此库层用<strong>表达式索引</strong>（哨兵 {@code 0}）。
 * ⚠️ 本实体<strong>不</strong>体现那个索引 —— 它只在 DDL 里
 * （ORM 表达不了表达式索引，这也是「库层比 ORM 强」的一处）。
 */
@Table(value = "probe", schema = "observability")
public class ProbeEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 归属服务器，可为 {@code null}（仅 HTTP） */
    private Long serverId;

    /** 探测类型（{@code ProbeKind.name()}） */
    private String kind;

    /** 目标字符串 */
    private String target;

    /** 探测间隔（秒） */
    private Integer intervalSeconds;

    /** 单次超时（毫秒） */
    private Integer timeoutMillis;

    /** 连续失败阈值 */
    private Integer failureThreshold;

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

    public Long getServerId() {
        return serverId;
    }

    public void setServerId(Long serverId) {
        this.serverId = serverId;
    }

    public String getKind() {
        return kind;
    }

    public void setKind(String kind) {
        this.kind = kind;
    }

    public String getTarget() {
        return target;
    }

    public void setTarget(String target) {
        this.target = target;
    }

    public Integer getIntervalSeconds() {
        return intervalSeconds;
    }

    public void setIntervalSeconds(Integer intervalSeconds) {
        this.intervalSeconds = intervalSeconds;
    }

    public Integer getTimeoutMillis() {
        return timeoutMillis;
    }

    public void setTimeoutMillis(Integer timeoutMillis) {
        this.timeoutMillis = timeoutMillis;
    }

    public Integer getFailureThreshold() {
        return failureThreshold;
    }

    public void setFailureThreshold(Integer failureThreshold) {
        this.failureThreshold = failureThreshold;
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
