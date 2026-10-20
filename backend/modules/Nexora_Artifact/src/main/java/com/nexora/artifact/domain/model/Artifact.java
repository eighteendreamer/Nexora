package com.nexora.artifact.domain.model;

import com.nexora.artifact.domain.ArtifactErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;

/**
 * 制品聚合（{@code 02} §三）。
 *
 * <h2>⚠️ 不可变</h2>
 * <p>登记后**没有 `update`**（{@code 01} D205：版本不可覆盖）—— 要改内容就发新版本。
 * 唯一会变的是 `status`（删除），用**条件更新**（`WHERE status='AVAILABLE'`）。
 *
 * <h2>⚠️⚠️ 载荷双向一致（`02` §3.3 不变式 4）</h2>
 * <ul>
 *   <li>{@code FILE} → `fileType` + `storageKey` 非空 **且** 四段 OCI 全空；</li>
 *   <li>{@code OCI} → 四段 OCI 全非空 **且** `fileType` / `storageKey` 为空。</li>
 * </ul>
 * ⚠️ 只写一半（「FILE 必须有 storageKey」）会留下「OCI 记录带一个孤立存储键」——
 * 那个键**永远不会被清理**（`purge` 只处理 FILE），而它占着配额。
 */
public final class Artifact {

    /** 描述上限（与库层 `varchar(200)` 同宽）。 */
    public static final int MAX_DESCRIPTION_LENGTH = 200;

    private final Long id;
    private final long tenantId;
    private final long repositoryId;
    private final ArtifactVersion version;
    private final ArtifactKind kind;
    private final FileType fileType;
    private final String storageKey;
    private final Checksum sha256;
    private final long sizeBytes;
    private final OciCoordinate oci;
    private final Long sourceRunId;
    private final String description;
    private final ArtifactStatus status;
    private final Instant createdAt;
    private final Instant updatedAt;
    private final Instant deletedAt;

    private Artifact(
            Long id,
            long tenantId,
            long repositoryId,
            ArtifactVersion version,
            ArtifactKind kind,
            FileType fileType,
            String storageKey,
            Checksum sha256,
            long sizeBytes,
            OciCoordinate oci,
            Long sourceRunId,
            String description,
            ArtifactStatus status,
            Instant createdAt,
            Instant updatedAt,
            Instant deletedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.repositoryId = repositoryId;
        this.version = version;
        this.kind = kind;
        this.fileType = fileType;
        this.storageKey = storageKey;
        this.sha256 = sha256;
        this.sizeBytes = sizeBytes;
        this.oci = oci;
        this.sourceRunId = sourceRunId;
        this.description = description;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.deletedAt = deletedAt;
    }

    /**
     * 登记一个制品（{@code 02} §3.3 的六条不变式在这里断言）。
     *
     * @param repository 仓库（提供 `kind` 与 `tenantId` —— 类型必须一致）
     * @param version    版本
     * @param kind       类型
     * @param fileType   文件类型（`FILE` 必填）
     * @param storageKey 存储键（`FILE` 必填；M19 的对象键）
     * @param sha256     校验和（两种类型都必填）
     * @param sizeBytes  大小（`OCI` 可为 0）
     * @param oci        OCI 坐标（`OCI` 必填）
     * @param sourceRunId 来源构建（可空）
     * @param description 描述（可空）
     * @param maxSizeBytes 单文件上限（配置，只能收紧）
     * @param now        时间
     * @return 聚合（`id` 空、`status` = AVAILABLE）
     */
    @SuppressWarnings("ParameterNumber")
    public static Artifact register(
            ArtifactRepository repository,
            String version,
            ArtifactKind kind,
            String fileType,
            String storageKey,
            String sha256,
            Long sizeBytes,
            OciCoordinate oci,
            Long sourceRunId,
            String description,
            long maxSizeBytes,
            Instant now) {
        if (kind == null) {
            throw ArtifactShapes.badRequest("必须指定制品类型（OCI 或 FILE）");
        }
        if (repository.id() == null) {
            throw ArtifactShapes.badRequest("仓库必须先落库（内部错误：仓库 id 为空）");
        }
        // 不变式 5：类型必须与仓库一致
        if (kind != repository.kind()) {
            throw new NexoraException(
                    ArtifactErrorCode.ARTIFACT_KIND_MISMATCH,
                    "这个仓库是 " + repository.kind() + " 类型，不能登记 " + kind + " 制品");
        }
        FileType parsedType = FileType.parseOrNull(fileType);
        String key = normalizeKey(storageKey);
        // 不变式 4（双向）：载荷与类型一致
        if (kind.isFile()) {
            if (parsedType == null) {
                throw new NexoraException(
                        ArtifactErrorCode.ARTIFACT_FILE_TYPE_INVALID, "文件类制品必须给出文件类型");
            }
            if (key == null) {
                throw new NexoraException(
                        ArtifactErrorCode.ARTIFACT_STORAGE_KEY_REQUIRED,
                        "文件类制品必须带存储键（先上传再登记）");
            }
            if (oci != null) {
                throw new NexoraException(
                        ArtifactErrorCode.ARTIFACT_KIND_MISMATCH,
                        "文件类制品不能带 OCI 坐标（会留下一个永远不会被清理的孤立字段）");
            }
        } else {
            if (oci == null) {
                throw new NexoraException(
                        ArtifactErrorCode.ARTIFACT_OCI_COORDINATE_INVALID,
                        "OCI 制品必须给出 registry / project / repository / tag 四段");
            }
            if (parsedType != null || key != null) {
                throw new NexoraException(
                        ArtifactErrorCode.ARTIFACT_KIND_MISMATCH,
                        "OCI 制品不能带文件类型或存储键（字节在 Harbor 里）");
            }
        }
        SizeBytes size = SizeBytes.of(sizeBytes);
        size.requireWithin(maxSizeBytes);
        return new Artifact(
                null,
                repository.tenantId(),
                repository.id(),
                ArtifactVersion.of(version),
                kind,
                parsedType,
                key,
                Checksum.of(sha256),
                size.value(),
                oci,
                sourceRunId,
                normalizeDescription(description),
                ArtifactStatus.AVAILABLE,
                now,
                now,
                null);
    }

    /**
     * 从持久化状态恢复（仓储读回 —— 不再校验）。
     *
     * @param id           标识
     * @param tenantId     租户
     * @param repositoryId 仓库
     * @param version      版本
     * @param kind         类型
     * @param fileType     文件类型
     * @param storageKey   存储键
     * @param sha256       校验和
     * @param sizeBytes    大小
     * @param oci          OCI 坐标（可空）
     * @param sourceRunId  来源构建
     * @param description  描述
     * @param status       状态
     * @param createdAt    创建时间
     * @param updatedAt    更新时间
     * @param deletedAt    删除时间
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static Artifact restore(
            Long id,
            long tenantId,
            long repositoryId,
            String version,
            ArtifactKind kind,
            String fileType,
            String storageKey,
            String sha256,
            long sizeBytes,
            OciCoordinate oci,
            Long sourceRunId,
            String description,
            ArtifactStatus status,
            Instant createdAt,
            Instant updatedAt,
            Instant deletedAt) {
        return new Artifact(
                id,
                tenantId,
                repositoryId,
                new ArtifactVersion(version),
                kind,
                FileType.parseOrNull(fileType),
                storageKey,
                new Checksum(sha256),
                sizeBytes,
                oci,
                sourceRunId,
                description,
                status,
                createdAt,
                updatedAt,
                deletedAt);
    }

    /**
     * 软删（`AVAILABLE → DELETED`）。
     *
     * <p>⚠️ **不删存储对象** —— 那由调用方在**事务外**做（`02` §3.5：先记账后执行）。
     *
     * @param now 时间
     * @return 新实例
     * @throws NexoraException 已删除（409）
     */
    public Artifact softDelete(Instant now) {
        if (status.isTerminal()) {
            throw new NexoraException(
                    ArtifactErrorCode.ARTIFACT_ALREADY_DELETED, "该制品已被删除");
        }
        return new Artifact(
                id, tenantId, repositoryId, version, kind, fileType, storageKey, sha256, sizeBytes,
                oci, sourceRunId, description, ArtifactStatus.DELETED, createdAt, now, now);
    }

    /**
     * 是否已过期（**派生值** —— `02` §3.2）。
     *
     * @param repository 仓库（提供保留期）
     * @param now        当前时间
     * @return {@code true} 表示已过期（⚠️ 仍可下载）
     */
    public boolean expired(ArtifactRepository repository, Instant now) {
        return repository.isExpired(createdAt, now);
    }

    /** 存储键归一：空白 → {@code null}（库层用 `IS NULL` 表达「没有」）。 */
    private static String normalizeKey(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        String trimmed = key.trim();
        for (int index = 0; index < trimmed.length(); index++) {
            char ch = trimmed.charAt(index);
            if (Character.isWhitespace(ch) || ch < 0x20 || ch == 0x7F) {
                throw ArtifactShapes.badRequest("存储键不得包含空白或控制字符");
            }
        }
        return trimmed;
    }

    /** 描述归一：空白 → {@code null}。 */
    private static String normalizeDescription(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.length() > MAX_DESCRIPTION_LENGTH) {
            throw ArtifactShapes.badRequest(
                    "描述不能超过 " + MAX_DESCRIPTION_LENGTH + " 个字符，实际：" + trimmed.length());
        }
        return trimmed;
    }

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 租户 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 仓库 */
    public long repositoryId() {
        return repositoryId;
    }

    /** @return 版本 */
    public ArtifactVersion version() {
        return version;
    }

    /** @return 类型 */
    public ArtifactKind kind() {
        return kind;
    }

    /** @return 文件类型（`OCI` 时为空） */
    public FileType fileType() {
        return fileType;
    }

    /** @return 存储键（`OCI` 时为空） */
    public String storageKey() {
        return storageKey;
    }

    /** @return 校验和 */
    public Checksum sha256() {
        return sha256;
    }

    /** @return 大小（`OCI` 可为 0） */
    public long sizeBytes() {
        return sizeBytes;
    }

    /** @return OCI 坐标（`FILE` 时为空） */
    public OciCoordinate oci() {
        return oci;
    }

    /** @return 来源构建（可空） */
    public Long sourceRunId() {
        return sourceRunId;
    }

    /** @return 描述（可空） */
    public String description() {
        return description;
    }

    /** @return 状态 */
    public ArtifactStatus status() {
        return status;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 更新时间 */
    public Instant updatedAt() {
        return updatedAt;
    }

    /** @return 删除时间（可空） */
    public Instant deletedAt() {
        return deletedAt;
    }
}
