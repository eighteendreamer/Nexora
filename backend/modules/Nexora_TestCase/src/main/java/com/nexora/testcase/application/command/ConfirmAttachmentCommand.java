package com.nexora.testcase.application.command;

/**
 * 确认附件上传完成的命令（{@code 04-api-contract.md} §7.4 的确认动作）。
 *
 * <p>⚠️ <strong>命令里只有 {@code storageKey}</strong>，没有目标状态 ——
 * 「是否就绪」**不是**客户端能声明的：服务端会拿这个键去 M19 查快照，
 * 只有核实通过才置 {@code READY}。
 * <p>这与 M07/M08 同一条判据：「客户端说完成了」<strong>不是证据</strong>。
 *
 * @param storageKey 对象存储键（M19 签发过、且已核实）
 */
public record ConfirmAttachmentCommand(String storageKey) {
}
