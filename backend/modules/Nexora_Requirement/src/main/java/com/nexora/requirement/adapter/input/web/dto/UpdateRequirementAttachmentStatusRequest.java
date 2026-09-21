package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.command.UpdateRequirementAttachmentStatusCommand;
import jakarta.validation.constraints.NotBlank;

/**
 * 更新附件上传状态请求。
 *
 * <p>对应 {@code 04-api-contract.md} §7.2。合法取值 {@code READY} / {@code FAILED} /
 * {@code PENDING}，合法流转由领域状态机判定：
 *
 * <table border="1">
 *   <caption>上传状态机</caption>
 *   <tr><th>from</th><th>to</th><th>允许</th></tr>
 *   <tr><td>{@code PENDING}</td><td>{@code READY} / {@code FAILED}</td><td>✅</td></tr>
 *   <tr><td>{@code FAILED}</td><td>{@code PENDING}</td><td>✅（重试）</td></tr>
 *   <tr><td>{@code READY}</td><td>任何</td><td>❌（就绪是单向的事实）</td></tr>
 * </table>
 *
 * <p><strong>状态名是字符串而不是枚举</strong>：声明成枚举会让非法值在反序列化阶段
 * 被框架拒绝，错误信息来自框架而不是本模块的错误码体系。
 *
 * @param uploadStatus 目标上传状态，必填
 */
public record UpdateRequirementAttachmentStatusRequest(
        @NotBlank(message = "上传状态不能为空")
        String uploadStatus) {

    /**
     * 转成应用层命令。
     *
     * @return 状态更新命令
     */
    public UpdateRequirementAttachmentStatusCommand toCommand() {
        return new UpdateRequirementAttachmentStatusCommand(uploadStatus);
    }
}
