package com.nexora.artifact.application.command;

/**
 * 登记制品命令（{@code 04} §3.1 —— 三段式的<b>第三段</b>）。
 *
 * <h2>⚠️ 两类制品用<b>同一个</b>请求体，但字段互斥</h2>
 * <ul>
 *   <li>{@code FILE} → {@code fileType} + {@code storageKey} 必填，四段 OCI 必须为空；</li>
 *   <li>{@code OCI} → 四段 OCI 必填，{@code fileType} / {@code storageKey} 必须为空。</li>
 * </ul>
 * 校验在<b>聚合的构造器</b>里做（{@code 02} §3.3 不变式 4）——
 * 不在服务层，也不在 DTO 层：那是同一规则的第二、第三个实现。
 *
 * @param repositoryId 仓库
 * @param version      版本
 * @param kind         类型（必须与仓库一致）
 * @param fileType     文件类型（`FILE` 必填）
 * @param storageKey   存储键（`FILE` 必填 —— M19 签发的那个）
 * @param sha256       校验和（两种类型都必填）
 * @param sizeBytes    大小（`OCI` 可为 0 / 可空）
 * @param ociRegistry  OCI registry（`OCI` 必填）
 * @param ociProject   OCI project（`OCI` 必填）
 * @param ociRepository OCI repository（`OCI` 必填）
 * @param ociTag       OCI tag（`OCI` 必填）
 * @param sourceRunId  来源构建（可空）
 * @param description  描述（可空）
 * @param confirmed    二次确认（缺 → 428）
 */
@SuppressWarnings("ParameterNumber")
public record RegisterArtifactCommand(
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
}
