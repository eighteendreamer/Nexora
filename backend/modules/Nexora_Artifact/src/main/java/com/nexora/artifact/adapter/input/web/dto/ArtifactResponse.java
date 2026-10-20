package com.nexora.artifact.adapter.input.web.dto;

import com.nexora.artifact.application.ArtifactView;
import java.time.Instant;

/**
 * 制品响应（{@code 04} §2.2 端点 4–7）。
 *
 * <p>⚠️ {@code storageKey} 明文回显：它是下载<b>凭据</b>，但真正取字节还要过
 * M19 的 {@code storage:download}（{@code 04} §一）。
 *
 * @param id            标识
 * @param repositoryId  仓库
 * @param repositoryName 仓库名
 * @param version       版本
 * @param kind          类型
 * @param fileType      文件类型（`OCI` 为空）
 * @param storageKey    存储键（`OCI` 为空）
 * @param sha256        校验和
 * @param sizeBytes     大小
 * @param ociRegistry   OCI registry
 * @param ociProject    OCI project
 * @param ociRepository OCI repository
 * @param ociTag        OCI tag
 * @param sourceRunId   来源构建（可空）
 * @param description   描述（可空）
 * @param status        状态
 * @param expired       是否已过期（派生）
 * @param expiresAt     过期时刻（派生；永久保留为 {@code null}）
 * @param artifactRef   规范引用
 * @param createdAt     创建时间
 * @param updatedAt     更新时间
 * @param deletedAt     删除时间（可空）
 */
@SuppressWarnings("ParameterNumber")
public record ArtifactResponse(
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
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static ArtifactResponse from(ArtifactView view) {
        return new ArtifactResponse(
                view.id(),
                view.repositoryId(),
                view.repositoryName(),
                view.version(),
                view.kind(),
                view.fileType(),
                view.storageKey(),
                view.sha256(),
                view.sizeBytes(),
                view.ociRegistry(),
                view.ociProject(),
                view.ociRepository(),
                view.ociTag(),
                view.sourceRunId(),
                view.description(),
                view.status(),
                view.expired(),
                view.expiresAt(),
                view.artifactRef(),
                view.createdAt(),
                view.updatedAt(),
                view.deletedAt());
    }
}
