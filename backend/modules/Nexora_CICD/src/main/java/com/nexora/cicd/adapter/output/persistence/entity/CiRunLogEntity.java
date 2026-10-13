package com.nexora.cicd.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/** 运行日志段持久化实体，对应 {@code devops.ci_run_log}（{@code V1400}，append-only）。 */
@Table(value = "ci_run_log", schema = "devops")
public class CiRunLogEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 运行 */
    private Long runId;

    /** 序号（run 内唯一） */
    private Integer seq;

    /** 种类（RUN_META / STEP_STARTED / STEP_OUTPUT / STEP_FINISHED） */
    private String kind;

    /** 步骤名（RUN_META 为 NULL） */
    private String stepName;

    /** 正文（**已脱敏**） */
    private String payload;

    /** 是否被截断 */
    private Boolean truncated;

    /** 时间 */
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

    /** @return 运行 */
    public Long getRunId() {
        return runId;
    }

    /** @param runId 运行 */
    public void setRunId(Long runId) {
        this.runId = runId;
    }

    /** @return 序号 */
    public Integer getSeq() {
        return seq;
    }

    /** @param seq 序号 */
    public void setSeq(Integer seq) {
        this.seq = seq;
    }

    /** @return 种类 */
    public String getKind() {
        return kind;
    }

    /** @param kind 种类 */
    public void setKind(String kind) {
        this.kind = kind;
    }

    /** @return 步骤名 */
    public String getStepName() {
        return stepName;
    }

    /** @param stepName 步骤名 */
    public void setStepName(String stepName) {
        this.stepName = stepName;
    }

    /** @return 正文 */
    public String getPayload() {
        return payload;
    }

    /** @param payload 正文 */
    public void setPayload(String payload) {
        this.payload = payload;
    }

    /** @return 是否截断 */
    public Boolean getTruncated() {
        return truncated;
    }

    /** @param truncated 是否截断 */
    public void setTruncated(Boolean truncated) {
        this.truncated = truncated;
    }

    /** @return 时间 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 时间 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
