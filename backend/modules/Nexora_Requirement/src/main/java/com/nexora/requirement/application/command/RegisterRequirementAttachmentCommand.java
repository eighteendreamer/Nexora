package com.nexora.requirement.application.command;

/**
 * 登记附件元数据的命令。
 *
 * <p>对应 {@code 04-api-contract.md} §7.1。
 *
 * <p><strong>{@code storageKey} 由前端生成</strong>（决策 D67）：M07 无法生成一个
 * 「与对象存储实际路径一致」的键（那需要 M19 的协调），而前端直传时它已经知道
 * 最终的键。若评审认为键应由后端生成，需要 M19 先提供「预分配键」的接口。
 *
 * @param fileName    文件名（必填，1–256 字符，禁路径分隔符与 {@code ..}）
 * @param fileSize    文件大小（字节，必须为正数）
 * @param contentType MIME 类型，可为 {@code null}
 * @param storageKey  对象存储键（必填，不接受 URL 形态）
 */
public record RegisterRequirementAttachmentCommand(
        String fileName,
        Long fileSize,
        String contentType,
        String storageKey) {
}
