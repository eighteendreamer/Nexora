package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskAttachmentView;
import java.time.Instant;

/**
 * 附件响应。
 *
 * <p>对应 {@code 04-api-contract.md} §7.1。
 *
 * <p><strong>不返回下载 URL，也不返回 {@code storageKey}</strong>：下载地址由对象
 * 存储（M19）的协调产生，M08 不生成 URL。{@code storageKey} 是可推断存储布局的
 * 内部标识，暴露它会让「存储实现」渗进本模块的契约。前端用
 * {@code downloadable} 决定是否显示下载按钮。
 *
 * <p><strong>{@code uploadStatus}</strong>：{@code PENDING} 表示元数据已登记、
 * 等待前端回调确认；只有 {@code READY} 的附件才可下载
 * （{@code downloadable == true}）。
 *
 * @param id           附件标识
 * @param fileName     文件名
 * @param fileSize     字节数
 * @param contentType  MIME 类型，可为 {@code null}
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
                view.uploadStatus(),
                view.downloadable(),
                view.createdAt(),
                view.createdBy());
    }
}
