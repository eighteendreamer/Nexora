package com.nexora.deployment.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 部署历史持久化实体，对应 {@code devops.deployment_step}（{@code V1500}）。
 *
 * <p>⚠️ append-only：仓储<strong>没有</strong> update / delete（{@code 02} §五）。
 * <p>⚠️ `(release_id, stage)` <strong>不唯一</strong>：健康检查重试会产生多条
 * `HEALTH_CHECK` —— 按 `id` 排序读。
 */
@Table(value = "deployment_step", schema = "devops")
public class DeploymentStepEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 发布 */
    private Long releaseId;

    /** 阶段 */
    private String stage;

    /** 结果 */
    private String status;

    /** 退出码（`SKIPPED` 为空） */
    private Integer exitCode;

    /** 输出（`SKIPPED` 为空；已截断） */
    private String output;

    /** 是否截断 */
    private Boolean truncated;

    /** 开始时间 */
    private Instant startedAt;

    /** 结束时间 */
    private Instant finishedAt;

    /** 写入时间 */
    private Instant createdAt;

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

    /** @return 发布 */
    public Long getReleaseId() {
        return releaseId;
    }

    /** @param releaseId 发布 */
    public void setReleaseId(Long releaseId) {
        this.releaseId = releaseId;
    }

    /** @return 阶段 */
    public String getStage() {
        return stage;
    }

    /** @param stage 阶段 */
    public void setStage(String stage) {
        this.stage = stage;
    }

    /** @return 结果 */
    public String getStatus() {
        return status;
    }

    /** @param status 结果 */
    public void setStatus(String status) {
        this.status = status;
    }

    /** @return 退出码 */
    public Integer getExitCode() {
        return exitCode;
    }

    /** @param exitCode 退出码 */
    public void setExitCode(Integer exitCode) {
        this.exitCode = exitCode;
    }

    /** @return 输出 */
    public String getOutput() {
        return output;
    }

    /** @param output 输出 */
    public void setOutput(String output) {
        this.output = output;
    }

    /** @return 是否截断 */
    public Boolean getTruncated() {
        return truncated;
    }

    /** @param truncated 是否截断 */
    public void setTruncated(Boolean truncated) {
        this.truncated = truncated;
    }

    /** @return 开始时间 */
    public Instant getStartedAt() {
        return startedAt;
    }

    /** @param startedAt 开始时间 */
    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    /** @return 结束时间 */
    public Instant getFinishedAt() {
        return finishedAt;
    }

    /** @param finishedAt 结束时间 */
    public void setFinishedAt(Instant finishedAt) {
        this.finishedAt = finishedAt;
    }

    /** @return 写入时间 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 写入时间 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
