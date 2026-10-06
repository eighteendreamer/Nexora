package com.nexora.testcase.application.command;

/**
 * 登记用例附件的命令（对应 {@code POST /api/v1/test-cases/{id}/attachments}）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.4。
 *
 * <p>⚠️ <strong>本阶段只登记元数据，不做文件上传</strong>（M19 Storage 未交付）：
 * 登记后附件的 {@code uploadStatus} 为 {@code PENDING}、{@code storageKey} 为空；
 * 前端拿到记录后自行上传，再回调确认。
 *
 * <p><strong>命令里没有 {@code storageKey}</strong>：它由上传完成后的确认动作产生，
 * 而<strong>不是</strong>用户能指定的——让客户端传 storageKey 等于让客户端
 * 决定「这个附件指向哪个对象」。
 *
 * <p><strong>{@code fileSize} 由客户端提供</strong>（服务端无法在上传前知道它），
 * 因此它<strong>不可信</strong>：库层有 {@code ck_test_case_attachment_size_non_negative}
 * 做下限校验，但「声明的 1 MB 实际上是 1 GB」这类不一致<strong>当前无法检测</strong>
 * ——已如实登记为已知缺口（M19 交付后可由对象存储回读真实大小）。
 *
 * @param fileName    原文件名（必填，1–256；不得含路径分隔符与控制字符）
 * @param fileSize    字节数（必填，{@code >= 0}）
 * @param contentType MIME 类型，可为 {@code null}（≤ 128）
 */
public record RegisterAttachmentCommand(
        String fileName,
        long fileSize,
        String contentType) {
}
