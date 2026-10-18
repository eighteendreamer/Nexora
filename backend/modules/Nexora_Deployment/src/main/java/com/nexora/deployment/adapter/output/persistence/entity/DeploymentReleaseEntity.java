package com.nexora.deployment.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 发布单持久化实体，对应 {@code devops.deployment_release}（{@code V1500}）。
 *
 * <p>⚠️ <strong>没有 `version` 列</strong>：状态迁移用条件更新
 * （{@code WHERE status = 期望值}，{@code 02} §4.1）。
 */
@Table(value = "deployment_release", schema = "devops")
public class DeploymentReleaseEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 目标 */
    private Long targetId;

    /** 目标名快照 */
    private String targetNameSnapshot;

    /** 环境 */
    private Long environmentId;

    /** 环境名快照 */
    private String environmentNameSnapshot;

    /** 保护级别快照 */
    private String protectionSnapshot;

    /** 版本号 */
    private String versionLabel;

    /** 制品引用（可空） */
    private String artifactRef;

    /** 类型（`DEPLOY` / `ROLLBACK`） */
    private String kind;

    /** 被回滚的发布（可空） */
    private Long rollbackOfReleaseId;

    /** 状态 */
    private String status;

    /** 发起人 */
    private String requestedBy;

    /** 发起时间 */
    private Instant requestedAt;

    /** 审批人（可空） */
    private String approvedBy;

    /** 审批时间（可空） */
    private Instant approvedAt;

    /** 拒绝理由（可空） */
    private String rejectReason;

    /** 开始时间（可空） */
    private Instant startedAt;

    /** 结束时间（可空） */
    private Instant finishedAt;

    /** 失败阶段（可空） */
    private String failedStage;

    /** 创建时间 */
    private Instant createdAt;

    /** 更新时间 */
    private Instant updatedAt;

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

    /** @return 目标 */
    public Long getTargetId() {
        return targetId;
    }

    /** @param targetId 目标 */
    public void setTargetId(Long targetId) {
        this.targetId = targetId;
    }

    /** @return 目标名快照 */
    public String getTargetNameSnapshot() {
        return targetNameSnapshot;
    }

    /** @param targetNameSnapshot 目标名快照 */
    public void setTargetNameSnapshot(String targetNameSnapshot) {
        this.targetNameSnapshot = targetNameSnapshot;
    }

    /** @return 环境 */
    public Long getEnvironmentId() {
        return environmentId;
    }

    /** @param environmentId 环境 */
    public void setEnvironmentId(Long environmentId) {
        this.environmentId = environmentId;
    }

    /** @return 环境名快照 */
    public String getEnvironmentNameSnapshot() {
        return environmentNameSnapshot;
    }

    /** @param environmentNameSnapshot 环境名快照 */
    public void setEnvironmentNameSnapshot(String environmentNameSnapshot) {
        this.environmentNameSnapshot = environmentNameSnapshot;
    }

    /** @return 保护级别快照 */
    public String getProtectionSnapshot() {
        return protectionSnapshot;
    }

    /** @param protectionSnapshot 保护级别快照 */
    public void setProtectionSnapshot(String protectionSnapshot) {
        this.protectionSnapshot = protectionSnapshot;
    }

    /** @return 版本号 */
    public String getVersionLabel() {
        return versionLabel;
    }

    /** @param versionLabel 版本号 */
    public void setVersionLabel(String versionLabel) {
        this.versionLabel = versionLabel;
    }

    /** @return 制品引用 */
    public String getArtifactRef() {
        return artifactRef;
    }

    /** @param artifactRef 制品引用 */
    public void setArtifactRef(String artifactRef) {
        this.artifactRef = artifactRef;
    }

    /** @return 类型 */
    public String getKind() {
        return kind;
    }

    /** @param kind 类型 */
    public void setKind(String kind) {
        this.kind = kind;
    }

    /** @return 被回滚的发布 */
    public Long getRollbackOfReleaseId() {
        return rollbackOfReleaseId;
    }

    /** @param rollbackOfReleaseId 被回滚的发布 */
    public void setRollbackOfReleaseId(Long rollbackOfReleaseId) {
        this.rollbackOfReleaseId = rollbackOfReleaseId;
    }

    /** @return 状态 */
    public String getStatus() {
        return status;
    }

    /** @param status 状态 */
    public void setStatus(String status) {
        this.status = status;
    }

    /** @return 发起人 */
    public String getRequestedBy() {
        return requestedBy;
    }

    /** @param requestedBy 发起人 */
    public void setRequestedBy(String requestedBy) {
        this.requestedBy = requestedBy;
    }

    /** @return 发起时间 */
    public Instant getRequestedAt() {
        return requestedAt;
    }

    /** @param requestedAt 发起时间 */
    public void setRequestedAt(Instant requestedAt) {
        this.requestedAt = requestedAt;
    }

    /** @return 审批人 */
    public String getApprovedBy() {
        return approvedBy;
    }

    /** @param approvedBy 审批人 */
    public void setApprovedBy(String approvedBy) {
        this.approvedBy = approvedBy;
    }

    /** @return 审批时间 */
    public Instant getApprovedAt() {
        return approvedAt;
    }

    /** @param approvedAt 审批时间 */
    public void setApprovedAt(Instant approvedAt) {
        this.approvedAt = approvedAt;
    }

    /** @return 拒绝理由 */
    public String getRejectReason() {
        return rejectReason;
    }

    /** @param rejectReason 拒绝理由 */
    public void setRejectReason(String rejectReason) {
        this.rejectReason = rejectReason;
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

    /** @return 失败阶段 */
    public String getFailedStage() {
        return failedStage;
    }

    /** @param failedStage 失败阶段 */
    public void setFailedStage(String failedStage) {
        this.failedStage = failedStage;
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
}
