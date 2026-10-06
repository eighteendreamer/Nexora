package com.nexora.testcase.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 用例附件持久化实体，对应 {@code project.test_case_attachment}
 * （{@code V903__test_case_collaboration.sql}）。
 *
 * <p><strong>本阶段只登记元数据，不做文件上传</strong>（M19 Storage 未交付）：
 * 新登记的行 {@code storage_key} 为空、{@code upload_status = 'PENDING'}。
 *
 * <p><strong>两条库层 CHECK 防的是「打不开的附件」</strong>：
 * <ul>
 *   <li>{@code ck_test_case_attachment_ready_has_key}：
 *       {@code READY} 时 {@code storage_key} 必须非空</li>
 *   <li>{@code ck_test_case_attachment_failed_no_key}：
 *       {@code FAILED} 时 {@code storage_key} 必须为空</li>
 * </ul>
 * 违反第一条的后果是<strong>一个用户以为存在、实际打不开的附件</strong>——
 * 这类缺陷<strong>不会在任何代码路径上报错</strong>，
 * 只在用户点击下载时表现为「文件不存在」。
 *
 * <p>⚠️ <strong>因此乐观锁更新必须用 {@code ignoreNulls = false}</strong>：
 * 「标记失败时清空 {@code storage_key}」是一个把列写成 {@code NULL} 的操作，
 * 用默认的 {@code ignoreNulls = true} 会让它<strong>静默无效</strong>，
 * 然后被库层 CHECK 拒绝 —— 用户看到「附件不可修改」而真实原因是「键没被清掉」。
 *
 * <p><strong>没有 {@code metadata} / jsonb 列</strong>
 * （{@code 02-domain-model.md} §8.3）：附件的元数据已经被结构化列表达；
 * 再加一个 {@code metadata} jsonb 会变成「任何东西都能塞进去」的通道，
 * 而它的内容<strong>没有契约、没有校验、没有类型</strong>。
 */
@Table(value = "test_case_attachment", schema = "project")
public class TestCaseAttachmentEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户隔离第一维；库层 {@code ck_test_case_attachment_tenant_positive} 要求正数。 */
    private Long tenantId;

    /** 所属用例。 */
    private Long testCaseId;

    /** 原文件名，{@code NOT NULL} 且非空白，≤ 256 字符。 */
    private String fileName;

    /** 字节数，{@code >= 0}（{@code ck_test_case_attachment_size_non_negative}）。 */
    private Long fileSize;

    /** MIME 类型，可为 {@code null}，≤ 128 字符。 */
    private String contentType;

    /** M19 Storage 的对象键，上传完成前为 {@code null}。**不得进事件载荷**（敏感值）。 */
    private String storageKey;

    /** {@code PENDING} / {@code READY} / {@code FAILED}（{@code ck_test_case_attachment_status}）。 */
    private String uploadStatus;

    /** 乐观锁版本，每次 UPDATE +1。 */
    private Long version;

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

    public Long getTestCaseId() {
        return testCaseId;
    }

    public void setTestCaseId(Long testCaseId) {
        this.testCaseId = testCaseId;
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

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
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
