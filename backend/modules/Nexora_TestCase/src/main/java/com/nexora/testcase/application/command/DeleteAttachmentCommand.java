package com.nexora.testcase.application.command;

/**
 * 删除用例附件的命令
 * （对应 {@code DELETE /api/v1/test-cases/{id}/attachments/{attachmentId}}）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.5。<strong>高危 + 二次确认</strong>。
 *
 * <p><strong>为什么删除附件是高危</strong>：附件是<strong>资料</strong>，
 * 而资料一旦删除就无法从数据库恢复（对象存储里的文件当前也不会被清理，
 * 但那条链路尚未交付，因此「删了就是删了」是当前的语义）。
 *
 * @param confirmed 是否已二次确认（{@code true} 才放行；缺省或 {@code false} → 428）
 */
public record DeleteAttachmentCommand(
        Boolean confirmed) {
}
