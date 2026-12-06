package com.nexora.cicd.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 运行持久化实体，对应 {@code devops.ci_run}（{@code V1400} —— **不软删**、无版本列）。
 *
 * <p>⚠️ 状态与时间的双向形状由库层 {@code ck_ci_run_status_shape}（五态）兜底——
 * 实体的空值组合必须与聚合方法保持一致（不做映射修正）。
 */
@Table(value = "ci_run", schema = "devops")
public class CiRunEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 流水线 */
    private Long pipelineId;

    /** 流水线名称快照 */
    private String pipelineNameSnapshot;

    /** 归属仓库 */
    private Long repositoryId;

    /** 定义版本 */
    private Integer revisionNo;

    /** 执行目标 */
    private Long runnerServerId;

    /** 触发来源（四值） */
    private String triggerKind;

    /** 触发者 */
    private String triggeredBy;

    /** 状态（五态） */
    private String status;

    /** 失败步骤名（仅 FAILED 有值） */
    private String failedStepName;

    /** 取消位 */
    private Boolean cancelRequested;

    /** 开始时间（可空） */
    private Instant startedAt;

    /** 结束时间（可空） */
    private Instant finishedAt;

    /** 重试链（可空） */
    private Long retryOfRunId;

    /** Git 分支快照（可空） */
    private String gitBranch;

    /** Git 提交 SHA 快照（可空） */
    private String commitSha;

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

    /** @return 流水线 */
    public Long getPipelineId() {
        return pipelineId;
    }

    /** @param pipelineId 流水线 */
    public void setPipelineId(Long pipelineId) {
        this.pipelineId = pipelineId;
    }

    /** @return 名称快照 */
    public String getPipelineNameSnapshot() {
        return pipelineNameSnapshot;
    }

    /** @param pipelineNameSnapshot 名称快照 */
    public void setPipelineNameSnapshot(String pipelineNameSnapshot) {
        this.pipelineNameSnapshot = pipelineNameSnapshot;
    }

    /** @return 归属仓库 */
    public Long getRepositoryId() {
        return repositoryId;
    }

    /** @param repositoryId 归属仓库 */
    public void setRepositoryId(Long repositoryId) {
        this.repositoryId = repositoryId;
    }

    /** @return 修订号 */
    public Integer getRevisionNo() {
        return revisionNo;
    }

    /** @param revisionNo 修订号 */
    public void setRevisionNo(Integer revisionNo) {
        this.revisionNo = revisionNo;
    }

    /** @return 执行目标 */
    public Long getRunnerServerId() {
        return runnerServerId;
    }

    /** @param runnerServerId 执行目标 */
    public void setRunnerServerId(Long runnerServerId) {
        this.runnerServerId = runnerServerId;
    }

    /** @return 触发来源 */
    public String getTriggerKind() {
        return triggerKind;
    }

    /** @param triggerKind 触发来源 */
    public void setTriggerKind(String triggerKind) {
        this.triggerKind = triggerKind;
    }

    /** @return 触发者 */
    public String getTriggeredBy() {
        return triggeredBy;
    }

    /** @param triggeredBy 触发者 */
    public void setTriggeredBy(String triggeredBy) {
        this.triggeredBy = triggeredBy;
    }

    /** @return 状态 */
    public String getStatus() {
        return status;
    }

    /** @param status 状态 */
    public void setStatus(String status) {
        this.status = status;
    }

    /** @return 失败步骤名 */
    public String getFailedStepName() {
        return failedStepName;
    }

    /** @param failedStepName 失败步骤名 */
    public void setFailedStepName(String failedStepName) {
        this.failedStepName = failedStepName;
    }

    /** @return 取消位 */
    public Boolean getCancelRequested() {
        return cancelRequested;
    }

    /** @param cancelRequested 取消位 */
    public void setCancelRequested(Boolean cancelRequested) {
        this.cancelRequested = cancelRequested;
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

    /** @return 重试链 */
    public Long getRetryOfRunId() {
        return retryOfRunId;
    }

    /** @param retryOfRunId 重试链 */
    public void setRetryOfRunId(Long retryOfRunId) {
        this.retryOfRunId = retryOfRunId;
    }

    /** @return Git 分支快照 */
    public String getGitBranch() {
        return gitBranch;
    }

    /** @param gitBranch Git 分支快照 */
    public void setGitBranch(String gitBranch) {
        this.gitBranch = gitBranch;
    }

    /** @return Git 提交 SHA 快照 */
    public String getCommitSha() {
        return commitSha;
    }

    /** @param commitSha Git 提交 SHA 快照 */
    public void setCommitSha(String commitSha) {
        this.commitSha = commitSha;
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
