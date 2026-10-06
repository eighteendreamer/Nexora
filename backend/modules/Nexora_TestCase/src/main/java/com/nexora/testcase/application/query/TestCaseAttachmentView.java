package com.nexora.testcase.application.query;

import java.time.Instant;

/**
 * 用例附件（读模型）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.4。
 *
 * <p>⚠️ <strong>不含 {@code storageKey}</strong>：它是敏感值
 * （拿到它就能直接访问对象），且当前<strong>本来就是空的</strong>
 * （本阶段只登记元数据，上传尚未发生）。
 * 需要下载时由服务端换取临时地址，而不是把 key 交给前端。
 *
 * @param id           附件标识
 * @param fileName     原文件名
 * @param fileSize     字节数（**客户端声明，不可信**）
 * @param contentType  MIME 类型，可为 {@code null}
 * @param uploadStatus {@code PENDING} / {@code READY} / {@code FAILED}
 * @param createdAt    登记时间
 * @param createdByName 登记人姓名，可为 {@code null}
 */
public record TestCaseAttachmentView(
        long id,
        String fileName,
        long fileSize,
        String contentType,
        String uploadStatus,
        Instant createdAt,
        String createdByName) {
}
