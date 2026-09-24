package com.nexora.task.application.command;

/**
 * 删除附件命令（<strong>高危，需二次确认</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.2。附件是<strong>物理删除</strong>
 * （行只存元数据，真正的内容在对象存储里），且外部对象键会失效，
 * 因此必须显式确认。
 *
 * @param confirmed 二次确认标记；不为 {@code true} 时返回 428
 */
public record DeleteTaskAttachmentCommand(Boolean confirmed) {
}
