package com.nexora.requirement.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 需求附件持久化实体，对应 {@code project.requirement_attachment}。
 *
 * <p><strong>只存元数据 + 外部对象键</strong>，不存文件内容（M19 Storage 尚未交付）。
 * {@code storageKey} 是**后端生成**的对象存储内部标识，<strong>不是 URL</strong>——
 * 库层 {@code ck_requirement_attachment_key_format} 的字符集不含 {@code ':'}，
 * 因此预签名 URL（带签名凭据）写不进来。这与 M06 的 {@code project_doc_link.url}
 * 方向相反（那里用 CHECK 要求它是 {@code https://} URL）。
 *
 * <p>{@code fileName} 是**用户提供**的，库层另有两条 CHECK 拒绝路径分隔符与 {@code ..}。
 *
 * <p>附件用<strong>物理删除</strong>（与评论的软删除刻意不同）：附件是「文件」的元数据，
 * 删掉元数据后文件本身仍在对象存储里，而「某个附件曾经存在过」由审计承载。
 */
@Table(value = "requirement_attachment", schema = "project")
public class RequirementAttachmentEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long tenantId;

    private Long requirementId;

    /** 用户提供的文件名，不含路径分隔符与 {@code ..}。 */
    private String fileName;

    /** 字节数，库层 {@code ck_requirement_attachment_size} 兜底 1..104857600。 */
    private Long fileSize;

    /** MIME 类型，可为 {@code null}。 */
    private String contentType;

    /** 对象存储键（**不是 URL**），字符集 {@code ^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$} 且不含 {@code ..}。 */
    private String storageKey;

    /** {@code PENDING} / {@code READY} / {@code FAILED}。 */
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

    public Long getRequirementId() {
        return requirementId;
    }

    public void setRequirementId(Long requirementId) {
        this.requirementId = requirementId;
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
