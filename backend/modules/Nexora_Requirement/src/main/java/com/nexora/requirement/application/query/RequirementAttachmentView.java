package com.nexora.requirement.application.query;

import java.time.Instant;

/**
 * 需求附件读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §7.1。
 *
 * <p><strong>{@code storageKey} 会返回给前端</strong>：它是前端生成并登记的，
 * 下载时前端需要它去对象存储取文件。这不是泄露——能读到附件元数据的人
 * 本来就有 {@code requirement:view}，而键本身不含凭据。
 *
 * @param id           附件标识
 * @param fileName     文件名
 * @param fileSize     文件大小（字节）
 * @param contentType  MIME 类型，可为 {@code null}
 * @param storageKey   对象存储键
 * @param uploadStatus 上传状态（{@code PENDING} / {@code READY} / {@code FAILED}）
 * @param createdAt    登记时间
 */
public record RequirementAttachmentView(
        Long id,
        String fileName,
        long fileSize,
        String contentType,
        String storageKey,
        String uploadStatus,
        Instant createdAt) {
}
