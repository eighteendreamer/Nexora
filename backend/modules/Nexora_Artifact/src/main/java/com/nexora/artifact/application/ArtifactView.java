package com.nexora.artifact.application;

import com.nexora.artifact.domain.model.Artifact;
import com.nexora.artifact.domain.model.ArtifactRepository;
import java.time.Instant;

/**
 * 制品视图（{@code 04} §2.2 端点 4–6 / 10）。
 *
 * <h2>⚠️ 过期是<b>派生值</b>，随每次读现算</h2>
 * <p>{@code expired} / {@code expiresAt} 由 {@code repository.retentionDays} 与
 * {@code createdAt} 现算（{@code 02} §3.2）—— 没有「过期状态」可以落后于配置。
 * 因此<b>缩短保留期后不需要任何写操作</b>，下一次读就会变。
 *
 * <h2>⚠️ {@code storageKey} 在响应里<b>明文回显</b></h2>
 * <p>它是下载的<b>凭据</b>（{@code 04} §一）—— 但拿到它还需要 M19 的
 * {@code storage:download} 权限才能真正取到字节，所以它不是越权手段。
 * 不给它，前端就没法调 M19 的下载端点（而本模块刻意不代理字节）。
 *
 * @param id            标识
 * @param repositoryId  仓库
 * @param repositoryName 仓库名（装配而来 —— 前端列表要显示）
 * @param version       版本
 * @param kind          类型
 * @param fileType      文件类型（`OCI` 为空）
 * @param storageKey    存储键（`OCI` 为空）
 * @param sha256        校验和
 * @param sizeBytes     大小（`OCI` 可为 0）
 * @param ociRegistry   OCI registry（`FILE` 为空）
 * @param ociProject    OCI project（`FILE` 为空）
 * @param ociRepository OCI repository（`FILE` 为空）
 * @param ociTag        OCI tag（`FILE` 为空）
 * @param sourceRunId   来源构建（可空）
 * @param description   描述（可空）
 * @param status        状态（`AVAILABLE` / `DELETED`）
 * @param expired       是否已过期（派生）
 * @param expiresAt     过期时刻（派生；永久保留时为 {@code null}）
 * @param artifactRef   规范引用（`file:<id>` / `oci:<registry>/<project>/<repo>:<tag>`）
 * @param createdAt     创建时间
 * @param updatedAt     更新时间
 * @param deletedAt     删除时间（可空）
 */
public record ArtifactView(
        long id,
        long repositoryId,
        String repositoryName,
        String version,
        String kind,
        String fileType,
        String storageKey,
        String sha256,
        long sizeBytes,
        String ociRegistry,
        String ociProject,
        String ociRepository,
        String ociTag,
        Long sourceRunId,
        String description,
        String status,
        boolean expired,
        Instant expiresAt,
        String artifactRef,
        Instant createdAt,
        Instant updatedAt,
        Instant deletedAt) {

    /**
     * 装配。
     *
     * @param artifact   聚合
     * @param repository 所属仓库（提供保留期与名字）
     * @param now        当前时间（过期是派生值，必须现算）
     * @return 视图
     */
    @SuppressWarnings("ParameterNumber")
    public static ArtifactView of(Artifact artifact, ArtifactRepository repository, Instant now) {
        boolean hasOci = artifact.oci() != null;
        return new ArtifactView(
                artifact.id(),
                artifact.repositoryId(),
                repository == null ? null : repository.name().value(),
                artifact.version().value(),
                artifact.kind().name(),
                artifact.fileType() == null ? null : artifact.fileType().name(),
                artifact.storageKey(),
                artifact.sha256().value(),
                artifact.sizeBytes(),
                hasOci ? artifact.oci().registry() : null,
                hasOci ? artifact.oci().project() : null,
                hasOci ? artifact.oci().repository() : null,
                hasOci ? artifact.oci().tag() : null,
                artifact.sourceRunId(),
                artifact.description(),
                artifact.status().name(),
                repository != null && artifact.expired(repository, now),
                repository == null ? null : repository.expiresAtFor(artifact.createdAt()),
                artifactRef(artifact),
                artifact.createdAt(),
                artifact.updatedAt(),
                artifact.deletedAt());
    }

    /**
     * 规范引用（{@code 04} §3.5）。
     *
     * <p>⚠️ 它只是<b>只读的拼装</b>，不是跨模块契约：M15 的 {@code artifactRef}
     * 是自由字符串（{@code 01} D208），平台不解析它。
     *
     * @param artifact 聚合
     * @return `file:<id>` 或 `oci:<registry>/<project>/<repo>:<tag>`
     */
    public static String artifactRef(Artifact artifact) {
        if (artifact.oci() != null) {
            return "oci:" + artifact.oci().pullReference();
        }
        return "file:" + artifact.id();
    }
}
