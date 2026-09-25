package com.nexora.audit.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 审计归档批次持久化实体，对应 {@code audit.audit_archive_batch}。
 *
 * <p><strong>本模块唯一带 {@code updatedAt} / {@code updatedBy} 的实体</strong>：
 * 它是流程表（状态机），而 {@link AuditLogEntity} 是不可变记录表。
 * 这个差异是有意的，不是遗漏——评审时请勿「统一」两者。
 */
@Table(value = "audit_archive_batch", schema = "audit")
public class AuditArchiveBatchEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 形如 {@code audit_log_2026_03}；库层约束比应用层宽松（额外放行 {@code audit_log_default}）。 */
    private String partitionName;

    private Instant rangeStart;

    private Instant rangeEnd;

    private Long rowCount;

    /** SHA-256，64 位小写十六进制。 */
    private String checksum;

    /** 第一阶段 {@code file:///...}；服务端必须校验路径在归档根目录之内。 */
    private String targetUri;

    private String status;

    private String failureReason;

    private Instant createdAt;

    private String createdBy;

    private Instant updatedAt;

    private String updatedBy;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getPartitionName() {
        return partitionName;
    }

    public void setPartitionName(String partitionName) {
        this.partitionName = partitionName;
    }

    public Instant getRangeStart() {
        return rangeStart;
    }

    public void setRangeStart(Instant rangeStart) {
        this.rangeStart = rangeStart;
    }

    public Instant getRangeEnd() {
        return rangeEnd;
    }

    public void setRangeEnd(Instant rangeEnd) {
        this.rangeEnd = rangeEnd;
    }

    public Long getRowCount() {
        return rowCount;
    }

    public void setRowCount(Long rowCount) {
        this.rowCount = rowCount;
    }

    public String getChecksum() {
        return checksum;
    }

    public void setChecksum(String checksum) {
        this.checksum = checksum;
    }

    public String getTargetUri() {
        return targetUri;
    }

    public void setTargetUri(String targetUri) {
        this.targetUri = targetUri;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }
}
