package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.query.RequirementAttachmentView;
import java.time.Instant;

/**
 * 附件响应。
 *
 * <p>对应 {@code 04-api-contract.md} §7.1 的响应形状。
 *
 * <p><strong>返回 {@code storageKey} 而不是下载 URL</strong>：下载地址由对象存储
 * （M19）的协调产生，M07 不生成 URL。把 URL 拼在响应里会让「存储实现」渗进
 * 本模块的契约，而换一个存储供应商就要改这里的响应形状。
 *
 * <p><strong>{@code uploadStatus}</strong>：{@code PENDING} 表示元数据已登记、
 * 等待前端回调确认；只有 {@code READY} 的附件才可下载。
 *
 * @param id           附件标识
 * @param fileName     文件名
 * @param fileSize     字节数
 * @param contentType  MIME 类型，可为 {@code null}
 * @param storageKey   对象存储键
 * @param uploadStatus 上传状态
 * @param createdAt    登记时间
 */
public record RequirementAttachmentResponse(
        Long id,
        String fileName,
        long fileSize,
        String contentType,
        String storageKey,
        String uploadStatus,
        Instant createdAt) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static RequirementAttachmentResponse from(RequirementAttachmentView view) {
        return new RequirementAttachmentResponse(
                view.id(),
                view.fileName(),
                view.fileSize(),
                view.contentType(),
                view.storageKey(),
                view.uploadStatus(),
                view.createdAt());
    }
}
