package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskAttachmentView;
import java.time.Instant;

/**
 * 附件响应。
 *
 * <p>对应 {@code 04-api-contract.md} §7.1。
 *
 * <p><strong>返回 {@code storageKey}，不返回下载 URL</strong>（2026-10-31 **O-47**）：
 * 下载地址由对象存储（M19）的协调产生，M08 不生成 URL；前端拿 key 去
 * {@code storageApi.downloadUrlByKey} 换临时地址。
 *
 * <p>⚠️ 早先这里刻意不返回 key，理由是「对象键属敏感值」。那条理由的**前提**
 * 是「服务端能代换临时地址」，而 M08 **没有**这个入口 ⇒ 附件**根本没有下载能力**。
 * 真正的防线在 M19（签发/下载都过租户校验），key 本身不含凭据。
 *
 * <p><strong>{@code uploadStatus}</strong>：{@code PENDING} 表示元数据已登记、
 * 等待前端回调确认；只有 {@code READY} 的附件才可下载
 * （{@code downloadable == true}）。
 *
 * @param id           附件标识
 * @param fileName     文件名
 * @param fileSize     字节数
 * @param contentType  MIME 类型，可为 {@code null}
 * @param storageKey   对象存储键（{@code PENDING} 时可能为 {@code null}）
 * @param uploadStatus 上传状态
 * @param downloadable 是否可下载
 * @param createdAt    登记时间
 * @param createdBy    登记人账号标识，可为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record TaskAttachmentResponse(
        long id,
        String fileName,
        long fileSize,
        String contentType,
        String storageKey,
        String uploadStatus,
        boolean downloadable,
        Instant createdAt,
        String createdBy) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskAttachmentResponse from(TaskAttachmentView view) {
        return new TaskAttachmentResponse(
                view.id(),
                view.fileName(),
                view.fileSize(),
                view.contentType(),
                view.storageKey(),
                view.uploadStatus(),
                view.downloadable(),
                view.createdAt(),
                view.createdBy());
    }
}
