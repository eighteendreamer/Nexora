package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.query.TestCaseAttachmentView;
import java.time.Instant;

/**
 * 用例附件响应（{@code GET /api/v1/test-cases/{id}/attachments}）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.4。
 *
 * <p>⚠️ <strong>不含 {@code storageKey}</strong>：它是敏感值
 * （拿到它就能直接访问对象），且当前本来就是空的（上传尚未发生）。
 *
 * @param id            附件标识
 * @param fileName      原文件名
 * @param fileSize      字节数（**客户端声明，不可信**）
 * @param contentType   MIME 类型，可为 {@code null}
 * @param uploadStatus  {@code PENDING} / {@code READY} / {@code FAILED}
 * @param createdAt     登记时间
 * @param createdByName 登记人姓名，可为 {@code null}
 */
public record TestCaseAttachmentResponse(
        long id,
        String fileName,
        long fileSize,
        String contentType,
        String uploadStatus,
        Instant createdAt,
        String createdByName) {

    /**
     * 由读模型构造。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TestCaseAttachmentResponse from(TestCaseAttachmentView view) {
        return new TestCaseAttachmentResponse(
                view.id(),
                view.fileName(),
                view.fileSize(),
                view.contentType(),
                view.uploadStatus(),
                view.createdAt(),
                view.createdByName());
    }
}
