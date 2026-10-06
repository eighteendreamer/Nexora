package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.command.RegisterAttachmentCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 登记用例附件请求（{@code POST /api/v1/test-cases/{id}/attachments}）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.4。
 *
 * <p>⚠️ <strong>本阶段只登记元数据，不做文件上传</strong>（M19 Storage 未交付）：
 * 登记后附件状态为 {@code PENDING}，前端拿到记录后自行上传，再回调确认。
 *
 * <p><strong>没有 {@code storageKey}</strong>：它由上传完成后的确认动作产生，
 * 而不是用户能指定的——让客户端传等于让客户端决定「这个附件指向哪个对象」。
 *
 * <p>⚠️ <strong>{@code fileSize} 是不可信输入</strong>（服务端在上传前无法验证）：
 * DTO 只校验「非负」，真正的上限在应用层（配置项
 * {@code nexora.testcase.attachment.max-size-bytes}，默认 20 MiB）。
 *
 * @param fileName    原文件名（必填，1–256）
 * @param fileSize    字节数（必填，{@code >= 0}）
 * @param contentType MIME 类型，可为 {@code null}（≤ 128）
 */
public record RegisterAttachmentRequest(
        @NotBlank(message = "附件文件名不能为空")
        @Size(max = 256, message = "附件文件名不能超过 256 个字符")
        String fileName,

        @NotNull(message = "附件大小不能为空")
        @PositiveOrZero(message = "附件大小不能为负数")
        Long fileSize,

        @Size(max = 128, message = "MIME 类型不能超过 128 个字符")
        String contentType) {

    /**
     * 转成应用层命令。
     *
     * @return 登记命令
     */
    public RegisterAttachmentCommand toCommand() {
        return new RegisterAttachmentCommand(fileName, fileSize, contentType);
    }
}
