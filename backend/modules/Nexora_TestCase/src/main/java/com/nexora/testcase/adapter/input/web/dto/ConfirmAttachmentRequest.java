package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.command.ConfirmAttachmentCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 确认附件上传完成（{@code PATCH /api/v1/test-cases/{id}/attachments/{attachmentId}}）。
 *
 * <p>⚠️ <strong>2026-10-09 新增</strong>：补上 {@code 04-api-contract} §7.4 里
 * <strong>一直缺失的「确认动作」</strong>。此前 M09 的附件只有
 * 登记 / 查询 / 删除三个端点，而 {@code TestCaseAttachment} 的领域方法与
 * 仓储注释里都写着「{@code storageKey} 由<u>上传完成后的确认动作</u>产生」——
 * 那个动作**没有实现**，于是附件**永远停在 {@code PENDING}**
 * （登记为 {@code OPEN-DECISIONS} O-45）。
 *
 * <p>⚠️ <strong>只有 {@code storageKey}</strong>：状态不由客户端指定 ——
 * 是否「就绪」由 M19 的核实结果决定（服务端查快照）。
 *
 * @param storageKey 对象存储键（**必须是 M19 为本租户签发过的**）
 */
public record ConfirmAttachmentRequest(
        @NotBlank(message = "对象存储键不能为空")
                @Size(max = 512, message = "对象存储键不能超过 512 个字符")
                String storageKey) {

    /**
     * 转成应用层命令。
     *
     * @return 确认命令
     */
    public ConfirmAttachmentCommand toCommand() {
        return new ConfirmAttachmentCommand(storageKey);
    }
}
