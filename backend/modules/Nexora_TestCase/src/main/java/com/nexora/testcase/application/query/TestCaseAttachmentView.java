package com.nexora.testcase.application.query;

import java.time.Instant;

/**
 * 用例附件（读模型）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.4。
 *
 * <p>⚠️ <strong>返回 {@code storageKey}</strong>（2026-10-31 **O-47** 统一三模块口径）：
 * 下载地址由对象存储（M19）协调产生，本模块不生成 URL；前端拿 key 去
 * {@code storageApi.downloadUrlByKey} 换临时地址。
 *
 * <p>早先不返回它的理由是「它是敏感值」，而那条理由的**前提**是
 * 「服务端能代换临时地址」—— M09 没有这个入口 ⇒ 附件**没有下载能力**。
 * 真正的防线在 M19（签发/下载都过租户校验），key 本身不含凭据。
 *
 * @param id           附件标识
 * @param fileName     原文件名
 * @param fileSize     字节数（**客户端声明，不可信**）
 * @param contentType  MIME 类型，可为 {@code null}
 * @param storageKey   对象存储键（{@code PENDING} 时为 {@code null}）
 * @param uploadStatus {@code PENDING} / {@code READY} / {@code FAILED}
 * @param createdAt    登记时间
 * @param createdByName 登记人姓名，可为 {@code null}
 */
public record TestCaseAttachmentView(
        long id,
        String fileName,
        long fileSize,
        String contentType,
        String storageKey,
        String uploadStatus,
        Instant createdAt,
        String createdByName) {
}
