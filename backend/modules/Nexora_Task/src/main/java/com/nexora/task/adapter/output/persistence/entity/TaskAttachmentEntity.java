package com.nexora.task.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 任务附件持久化实体，对应 {@code project.task_attachment}
 * （{@code V801__task_collaboration.sql}）。
 *
 * <p>只存元数据 + 外部对象键（{@code storage_key}），不存文件内容（M19 未交付）。
 * 形状与 M07 的 {@code RequirementAttachmentEntity} 逐字相同。
 *
 * <p>{@code upload_status} 存枚举名：{@code PENDING} / {@code READY} / {@code FAILED}
 * （库层 {@code ck_task_attachment_status}）。
 *
 * <p><strong>没有特殊类型列</strong>：{@code storage_key} 是 {@code varchar(512)}
 * 而不是 {@code jsonb}——它是对象存储的内部标识（**不是 URL**，字符集不含 {@code :}）。
 */
@Table(value = "task_attachment", schema = "project")
public class TaskAttachmentEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long tenantId;

    private Long taskId;

    /** 用户提供的文件名（不含路径分隔符与 {@code ..}）。 */
    private String fileName;

    private Long fileSize;

    private String contentType;

    /** 对象存储的内部标识（不是 URL）。 */
    private String storageKey;

    private String uploadStatus;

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

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public Long getTaskId() {
        return taskId;
    }

    public void setTaskId(Long taskId) {
        this.taskId = taskId;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public Long getFileSize() {
        return fileSize;
    }

    public void setFileSize(Long fileSize) {
        this.fileSize = fileSize;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public void setStorageKey(String storageKey) {
        this.storageKey = storageKey;
    }

    public String getUploadStatus() {
        return uploadStatus;
    }

    public void setUploadStatus(String uploadStatus) {
        this.uploadStatus = uploadStatus;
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
