package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.RegisterTaskAttachmentCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 登记任务附件元数据请求。
 *
 * <p>对应 {@code 04-api-contract.md} §7.1。
 *
 * <p><strong>{@code storageKey} 由调用方传入</strong>（决策 D61）：M19 Storage
 * 未交付，因此第一阶段由前端直传对象存储后把最终键登记进来（与 M07 的
 * {@code requirement_attachment} 相同做法）。接口<strong>不接受 URL</strong>
 * ——库层 CHECK 拒绝含 {@code ':'} 的值，而领域值对象 {@code StorageKey}
 * 会先给出一个可读的 400。
 *
 * <p><strong>{@code fileSize} 的上限不在注解里</strong>：上限来自配置
 * （{@code nexora.task.attachment.max-size-bytes}，默认 20MB），是租户可调的。
 * 硬编码在注解里会让「改配置」需要重新发布后端。这里只断言正数。
 *
 * <p><strong>{@code uploadStatus} 是字符串</strong>：取值 {@code PENDING} /
 * {@code READY} / {@code FAILED}，转换与状态机由应用层判定，
 * 非法值返回 {@code TASK_ATTACHMENT_STATUS_INVALID}。
 *
 * @param fileName     文件名（1–256，不含路径分隔符与 {@code ..}），必填
 * @param fileSize     字节数（&gt; 0），必填
 * @param contentType  MIME 类型（≤ 255），可为 {@code null}
 * @param storageKey   对象存储键（字符集 {@code [A-Za-z0-9/_.-]}、不含 {@code :}），必填
 * @param uploadStatus 上传状态（{@code PENDING} / {@code READY} / {@code FAILED}），可为 {@code null}
 */
public record RegisterTaskAttachmentRequest(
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
        String storageKey,
        String uploadStatus) {

    /**
     * 转成应用层命令。
     *
     * @return 登记命令
     */
    public RegisterTaskAttachmentCommand toCommand() {
        return new RegisterTaskAttachmentCommand(
                fileName, fileSize, contentType, storageKey, uploadStatus);
    }
}
