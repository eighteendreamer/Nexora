package com.nexora.task.application.command;

/**
 * 登记附件元数据的命令（对应 {@code POST /api/v1/tasks/{taskId}/attachments}）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.1。<strong>{@code storageKey} 由调用方传入</strong>
 * ——M19 Storage 未交付，第一阶段与 M07 的 {@code requirement_attachment} 相同做法；
 * M19 交付后应改为后端生成（登记为跨模块待办）。
 *
 * @param fileName     文件名（不含 {@code /} {@code \} 与 {@code ..}）
 * @param fileSize     文件大小（字节，{@code (0, 配置上限]}）
 * @param contentType  MIME 类型，可为 {@code null}
 * @param storageKey   存储对象键（字符集 {@code [A-Za-z0-9/_.-]}，不含 {@code :}）
 * @param uploadStatus 初始上传状态（{@code PENDING} / {@code READY} / {@code FAILED}）
 */
public record RegisterTaskAttachmentCommand(
        String fileName,
        Long fileSize,
        String contentType,
        String storageKey,
        String uploadStatus) {
}
