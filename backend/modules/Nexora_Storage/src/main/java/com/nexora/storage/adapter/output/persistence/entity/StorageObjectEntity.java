package com.nexora.storage.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 对象持久化实体，对应 {@code platform.storage_object}（{@code V1900}）。
 *
 * <p>⚠️ <strong>本表<u>不记</u>「对象属于哪个需求 / 任务 / 用例」</strong> ——
 * 归属归各模块的 {@code *_attachment} 表（{@code 00-scope} D3）。
 * 在本表加一个 {@code requirement_id} 就是<strong>两处真相</strong>。
 *
 * <p>⚠️ <strong>库层 {@code ck_storage_object_key_tenant} 要求键的租户前缀等于
 * {@code tenant_id}</strong> —— 它拦住「往别人的前缀里登记对象」这类事故，
 * 而这类事故<strong>不报错</strong>，只在跨租户查询时才表现为「看到了别人的数据」。
 *
 * <p>⚠️ 本表<strong>没有 jsonb 列</strong>，因此不需要 {@code JsonbStringTypeHandler}。
 */
@Table(value = "storage_object", schema = "platform")
public class StorageObjectEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 对象键（形状固定：{@code t{tenantId}/{yyyy}/{MM}/{ULID}}） */
    private String objectKey;

    /** 状态（PENDING / READY / FAILED / DELETED） */
    private String status;

    /** 预分配时客户端申报的大小（决定单次 / 分片） */
    private Long declaredSize;

    /** 核实后的真实大小 */
    private Long size;

    /** MIME 类型 */
    private String contentType;

    /** provider 返回的 ETag（含引号） */
    private String etag;

    /** 分片上传的会话 id */
    private String uploadId;

    /** 创建人 */
    private String createdBy;

    /** 创建时刻 */
    private Instant createdAt;

    /** 核实通过时刻 */
    private Instant verifiedAt;

    /** 删除时刻 */
    private Instant deletedAt;

    /** 到期时刻 */
    private Instant expiresAt;

    /** 乐观锁版本 */
    private Long version;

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

    public String getObjectKey() {
        return objectKey;
    }

    public void setObjectKey(String objectKey) {
        this.objectKey = objectKey;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Long getDeclaredSize() {
        return declaredSize;
    }

    public void setDeclaredSize(Long declaredSize) {
        this.declaredSize = declaredSize;
    }

    public Long getSize() {
        return size;
    }

    public void setSize(Long size) {
        this.size = size;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public String getEtag() {
        return etag;
    }

    public void setEtag(String etag) {
        this.etag = etag;
    }

    public String getUploadId() {
        return uploadId;
    }

    public void setUploadId(String uploadId) {
        this.uploadId = uploadId;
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

    public Instant getVerifiedAt() {
        return verifiedAt;
    }

    public void setVerifiedAt(Instant verifiedAt) {
        this.verifiedAt = verifiedAt;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }
}
