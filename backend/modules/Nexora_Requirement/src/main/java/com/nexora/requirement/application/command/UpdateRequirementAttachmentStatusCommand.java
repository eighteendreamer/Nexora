package com.nexora.requirement.application.command;

/**
 * 更新附件上传状态的命令。
 *
 * <p>对应 {@code 04-api-contract.md} §7.2。
 *
 * <p><strong>目标是字符串而不是枚举</strong>：「外部状态名 → 枚举」的转换只应有一处
 * （与 {@code UpdateRequirementCommand} 的 {@code requirementType} 同一取舍）。
 * 声明成枚举会让非法值在反序列化阶段被框架拒绝，错误信息来自框架而不是本模块的
 * 错误码体系，于是同一个「状态名写错了」在前端要按两种形状处理。
 *
 * <p><strong>命令里没有 {@code attachmentId}</strong>：它来自 URL 路径，
 * 由控制器作为方法参数传给用例——把它塞进命令体会让「命令体里的 id」与
 * 「路径里的 id」有两个来源，两者不一致时无法判断该信哪个。
 *
 * @param uploadStatus 目标上传状态（{@code READY} / {@code FAILED} / {@code PENDING}）
 */
public record UpdateRequirementAttachmentStatusCommand(String uploadStatus) {
}
