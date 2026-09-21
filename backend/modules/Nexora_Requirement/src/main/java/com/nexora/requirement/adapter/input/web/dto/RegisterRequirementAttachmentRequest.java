package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.command.RegisterRequirementAttachmentCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 登记附件元数据请求。
 *
 * <p>对应 {@code 04-api-contract.md} §7.1。
 *
 * <p><strong>{@code storageKey} 由前端生成</strong>（决策 D67）：前端直传时它已经
 * 知道对象存储的最终键。这里<strong>不接受 URL</strong>——库层 CHECK 拒绝含
 * {@code ':'} 的值，而领域值对象 {@code StorageKey} 会先给出一个可读的 400。
 *
 * <p><strong>{@code fileSize} 的上限不在注解里</strong>：上限来自配置
 * （{@code requirement.attachment.max-size-bytes}，默认 20MB），
 * 是租户可调的。硬编码在注解里会让「改配置」需要重新发布后端。
 *
 * @param fileName    文件名（1–256），必填
 * @param fileSize    字节数（&gt; 0），必填
 * @param contentType MIME 类型，可为 {@code null}
 * @param storageKey  对象存储键（前端生成），必填
 */
public record RegisterRequirementAttachmentRequest(
        @NotBlank(message = "附件文件名不能为空")
        @Size(max = 256, message = "附件文件名不能超过 256 个字符")
        String fileName,
        @NotNull(message = "附件大小不能为空")
        @Positive(message = "附件大小必须为正数")
        Long fileSize,
        @Size(max = 255, message = "MIME 类型不能超过 255 个字符")
        String contentType,
        @NotBlank(message = "对象存储键不能为空")
        @Size(max = 512, message = "对象存储键不能超过 512 个字符")
        String storageKey) {

    /**
     * 转成应用层命令。
     *
     * @return 登记命令
     */
    public RegisterRequirementAttachmentCommand toCommand() {
        return new RegisterRequirementAttachmentCommand(
                fileName, fileSize, contentType, storageKey);
    }
}
