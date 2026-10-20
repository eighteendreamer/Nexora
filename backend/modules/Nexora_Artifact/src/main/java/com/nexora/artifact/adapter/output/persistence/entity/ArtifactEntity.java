package com.nexora.artifact.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 制品持久化实体，对应 {@code devops.artifact}（{@code V1600}）。
 *
 * <p>⚠️ 本表<b>没有</b> {@code version} 列：制品登记后不可改（{@code 02} §3.1）——
 * 唯一会变的 {@code status} 用<b>条件更新</b>，不需要乐观锁。
 *
 * <p>⚠️ {@code sha256} 在库里是 {@code CHAR(64)}（定长），读出时 PG 已去掉补齐空格；
 * 但<b>写入</b>时必须恰好 64 位（值对象保证），否则 {@code ck_artifact_sha256} 会拒。
 */
@Table(value = "artifact", schema = "devops")
public class ArtifactEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 仓库（FK） */
    private Long repositoryId;

    /** 版本（同仓库内唯一，软删后释放） */
    private String version;

    /** 类型（`OCI` / `FILE`） */
    private String kind;

    /** 文件类型（`FILE` 必填） */
    private String fileType;

    /** 存储键（`FILE` 必填；M19 的对象键） */
    private String storageKey;

    /** 校验和（64 位小写 hex） */
    private String sha256;

    /** 大小（字节；`OCI` 可为 0） */
    private Long sizeBytes;

    /** OCI registry（`OCI` 必填） */
    private String ociRegistry;

    /** OCI project（`OCI` 必填） */
    private String ociProject;

    /** OCI repository（`OCI` 必填） */
    private String ociRepository;

    /** OCI tag（`OCI` 必填） */
    private String ociTag;

    /** 来源构建（M14 的 id，只存 id 不建 FK） */
    private Long sourceRunId;

    /** 描述（可空） */
    private String description;

    /** 状态（`AVAILABLE` / `DELETED`） */
    private String status;

    /** 创建时间 */
    private Instant createdAt;

    /** 更新时间 */
    private Instant updatedAt;

    /** 删除时间（`DELETED` 时必有） */
    private Instant deletedAt;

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

    /** @return 仓库 */
    public Long getRepositoryId() {
        return repositoryId;
    }

    /** @param repositoryId 仓库 */
    public void setRepositoryId(Long repositoryId) {
        this.repositoryId = repositoryId;
    }

    /** @return 版本 */
    public String getVersion() {
        return version;
    }

    /** @param version 版本 */
    public void setVersion(String version) {
        this.version = version;
    }

    /** @return 类型 */
    public String getKind() {
        return kind;
    }

    /** @param kind 类型 */
    public void setKind(String kind) {
        this.kind = kind;
    }

    /** @return 文件类型 */
    public String getFileType() {
        return fileType;
    }

    /** @param fileType 文件类型 */
    public void setFileType(String fileType) {
        this.fileType = fileType;
    }

    /** @return 存储键 */
    public String getStorageKey() {
        return storageKey;
    }

    /** @param storageKey 存储键 */
    public void setStorageKey(String storageKey) {
        this.storageKey = storageKey;
    }

    /** @return 校验和 */
    public String getSha256() {
        return sha256;
    }

    /** @param sha256 校验和 */
    public void setSha256(String sha256) {
        this.sha256 = sha256;
    }

    /** @return 大小 */
    public Long getSizeBytes() {
        return sizeBytes;
    }

    /** @param sizeBytes 大小 */
    public void setSizeBytes(Long sizeBytes) {
        this.sizeBytes = sizeBytes;
    }

    /** @return OCI registry */
    public String getOciRegistry() {
        return ociRegistry;
    }

    /** @param ociRegistry OCI registry */
    public void setOciRegistry(String ociRegistry) {
        this.ociRegistry = ociRegistry;
    }

    /** @return OCI project */
    public String getOciProject() {
        return ociProject;
    }

    /** @param ociProject OCI project */
    public void setOciProject(String ociProject) {
        this.ociProject = ociProject;
    }

    /** @return OCI repository */
    public String getOciRepository() {
        return ociRepository;
    }

    /** @param ociRepository OCI repository */
    public void setOciRepository(String ociRepository) {
        this.ociRepository = ociRepository;
    }

    /** @return OCI tag */
    public String getOciTag() {
        return ociTag;
    }

    /** @param ociTag OCI tag */
    public void setOciTag(String ociTag) {
        this.ociTag = ociTag;
    }

    /** @return 来源构建 */
    public Long getSourceRunId() {
        return sourceRunId;
    }

    /** @param sourceRunId 来源构建 */
    public void setSourceRunId(Long sourceRunId) {
        this.sourceRunId = sourceRunId;
    }

    /** @return 描述 */
    public String getDescription() {
        return description;
    }

    /** @param description 描述 */
    public void setDescription(String description) {
        this.description = description;
    }

    /** @return 状态 */
    public String getStatus() {
        return status;
    }

    /** @param status 状态 */
    public void setStatus(String status) {
        this.status = status;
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

    /** @return 删除时间 */
    public Instant getDeletedAt() {
        return deletedAt;
    }

    /** @param deletedAt 删除时间 */
    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }
}
