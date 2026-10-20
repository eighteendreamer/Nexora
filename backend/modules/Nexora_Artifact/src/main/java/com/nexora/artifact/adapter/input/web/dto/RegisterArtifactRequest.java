package com.nexora.artifact.adapter.input.web.dto;

import com.nexora.artifact.application.command.RegisterArtifactCommand;

/**
 * 登记制品请求体（{@code 04} §3.1）。
 *
 * <p>⚠️ 两类制品用<b>同一个</b>请求体，字段互斥；校验在聚合构造器里
 * （{@code 02} §3.3 不变式 4 —— 不在 DTO 层做第二份）。
 *
 * @param repositoryId  仓库
 * @param version       版本
 * @param kind          类型
 * @param fileType      文件类型（`FILE` 必填）
 * @param storageKey    存储键（`FILE` 必填）
 * @param sha256        校验和
 * @param sizeBytes     大小（`OCI` 可空）
 * @param ociRegistry   OCI registry
 * @param ociProject    OCI project
 * @param ociRepository OCI repository
 * @param ociTag        OCI tag
 * @param sourceRunId   来源构建（可空）
 * @param description   描述（可空）
 * @param confirmed     二次确认（缺 → 428）
 */
@SuppressWarnings("ParameterNumber")
public record RegisterArtifactRequest(
        Long repositoryId,
        String version,
        String kind,
        String fileType,
        String storageKey,
        String sha256,
        Long sizeBytes,
        String ociRegistry,
        String ociProject,
        String ociRepository,
        String ociTag,
        Long sourceRunId,
        String description,
        Boolean confirmed) {

    /**
     * 转命令。
     *
     * @return 命令
     */
    public RegisterArtifactCommand toCommand() {
        return new RegisterArtifactCommand(
                repositoryId,
                version,
                kind,
                fileType,
                storageKey,
                sha256,
                sizeBytes,
                ociRegistry,
                ociProject,
                ociRepository,
                ociTag,
                sourceRunId,
                description,
                confirmed);
    }
}
