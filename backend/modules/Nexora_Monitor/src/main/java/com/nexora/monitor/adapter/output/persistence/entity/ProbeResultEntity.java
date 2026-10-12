package com.nexora.monitor.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 探测记录持久化实体，对应 {@code observability.probe_result}（{@code V1200}）。
 *
 * <h2>⚠️ 只追加 —— 本实体没有 {@code update} 的用法</h2>
 * <p>它是<strong>事实表</strong>：一次历史探测的结果不会被修改。
 * 仓储接口上<strong>没有</strong> {@code update} / {@code delete} 方法
 * （不是遗漏，而是让「改历史」在编译期就不可能）。
 *
 * <h2>⚠️ {@code success} 是 {@code boolean NOT NULL} —— 它<u>没有</u>「未知」这一档</h2>
 * <p>与 {@code metric_rollup} 的可空值<strong>刻意不同</strong>：
 * 探测只有成 / 败两种结果，而「连不上」本身就是<strong>结果</strong>，不是「采不到」。
 */
@Table(value = "probe_result", schema = "observability")
public class ProbeResultEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 探测项标识 */
    private Long probeId;

    /** 探测时刻 */
    private Instant probedAt;

    /** 是否成功 */
    private Boolean success;

    /** 耗时（毫秒），可为 {@code null} */
    private Integer latencyMs;

    /** HTTP 状态码，可为 {@code null} */
    private Integer statusCode;

    /** 失败原因（成功时为 {@code null}） */
    private String failureReason;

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

    public Long getProbeId() {
        return probeId;
    }

    public void setProbeId(Long probeId) {
        this.probeId = probeId;
    }

    public Instant getProbedAt() {
        return probedAt;
    }

    public void setProbedAt(Instant probedAt) {
        this.probedAt = probedAt;
    }

    public Boolean getSuccess() {
        return success;
    }

    public void setSuccess(Boolean success) {
        this.success = success;
    }

    public Integer getLatencyMs() {
        return latencyMs;
    }

    public void setLatencyMs(Integer latencyMs) {
        this.latencyMs = latencyMs;
    }

    public Integer getStatusCode() {
        return statusCode;
    }

    public void setStatusCode(Integer statusCode) {
        this.statusCode = statusCode;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
    }
}
