package com.nexora.task.application.query;

import java.time.Instant;

/**
 * 附件读模型（对应 {@code GET /api/v1/tasks/{taskId}/attachments}）。
 *
 * <p>对应 {@code 04-api-contract.md} §7。<strong>返回 {@code storageKey}</strong>
 * （2026-10-31 **O-47** 统一三模块口径）：下载地址由对象存储（M19）协调产生，
 * 本模块不生成 URL；前端拿 key 去 {@code storageApi.downloadUrlByKey} 换临时地址。
 *
 * <p>⚠️ 早先这里刻意不返回 key（理由：「对象键属敏感值，暴露它会让调用方依赖存储布局」）——
 * 那条理由的**前提**是「服务端能代换临时地址」，而本模块**没有**这个入口
 * ⇒ 结果是 M08 的附件**根本没有下载能力**（M07 有、M09 也没有）。
 * 真正的防线在 M19：签发/下载都要过租户校验，key 本身不含凭据。
 *
 * @param id           附件标识
 * @param fileName     文件名
 * @param fileSize     文件大小（字节）
 * @param contentType  MIME 类型，可为 {@code null}
 * @param storageKey   对象存储键（{@code PENDING} 时可能为 {@code null}）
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
        String storageKey,
        String uploadStatus,
        boolean downloadable,
        Instant createdAt,
        String createdBy) {
}
