package com.nexora.task.application.query;

import java.time.Instant;

/**
 * 附件读模型（对应 {@code GET /api/v1/tasks/{taskId}/attachments}）。
 *
 * <p>对应 {@code 04-api-contract.md} §7。<strong>刻意不返回 {@code storageKey}</strong>
 * ——它是外部对象键，属敏感值（{@code 01-module-design.md} §10.4 的审计禁令同一取舍：
 * 暴露它会让调用方开始依赖存储布局，且对象键可被用来直接访问对象存储）。
 *
 * @param id           附件标识
 * @param fileName     文件名
 * @param fileSize     文件大小（字节）
 * @param contentType  MIME 类型，可为 {@code null}
 * @param uploadStatus 上传状态（{@code PENDING} / {@code READY} / {@code FAILED}）
 * @param downloadable 是否可下载（仅 {@code READY} 为 {@code true}）
 * @param createdAt    创建时间
 * @param createdBy    创建人账号标识，可为 {@code null}
 */
public record TaskAttachmentView(
        long id,
        String fileName,
        long fileSize,
        String contentType,
        String uploadStatus,
        boolean downloadable,
        Instant createdAt,
        String createdBy) {
}
