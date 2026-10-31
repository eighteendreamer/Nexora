package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.query.TestCaseAttachmentView;
import java.time.Instant;

/**
 * 用例附件响应（{@code GET /api/v1/test-cases/{id}/attachments}）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.4。
 *
 * <p>⚠️ <strong>返回 {@code storageKey}</strong>（2026-10-31 **O-47** 统一三模块口径）：
 * 下载地址由对象存储（M19）协调产生；前端拿 key 去
 * {@code storageApi.downloadUrlByKey} 换临时地址。真正的防线在 M19
 * （签发/下载都过租户校验），key 本身不含凭据。
 *
 * @param id            附件标识
 * @param fileName      原文件名
 * @param fileSize      字节数（**客户端声明，不可信**）
 * @param contentType   MIME 类型，可为 {@code null}
 * @param storageKey    对象存储键（{@code PENDING} 时为 {@code null}）
 * @param uploadStatus  {@code PENDING} / {@code READY} / {@code FAILED}
 * @param createdAt     登记时间
 * @param createdByName 登记人姓名，可为 {@code null}
 */
public record TestCaseAttachmentResponse(
        long id,
        String fileName,
        long fileSize,
        String contentType,
        String storageKey,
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
                view.storageKey(),
                view.uploadStatus(),
                view.createdAt(),
                view.createdByName());
    }
}
