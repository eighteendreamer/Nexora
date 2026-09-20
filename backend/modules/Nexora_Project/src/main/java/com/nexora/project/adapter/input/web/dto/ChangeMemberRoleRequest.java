package com.nexora.project.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 变更成员项目角色请求（<strong>高危</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.3。
 *
 * <p><strong>{@code role} 用 {@code @NotBlank} + 正则而不是枚举类型</strong>：
 * 声明成枚举会让「传了 {@code ADMIN}」被 Jackson 在反序列化阶段拒绝，
 * 错误信息来自框架而不是本模块的错误码体系。用字符串 + 正则，
 * 校验失败走同一套 {@code BAD_REQUEST} 响应形状。
 *
 * @param role 新项目角色（{@code OWNER} / {@code MEMBER} / {@code VIEWER}）
 */
public record ChangeMemberRoleRequest(
        @NotBlank(message = "项目角色不能为空")
        @Pattern(
                regexp = "OWNER|MEMBER|VIEWER",
                message = "项目角色只能是 OWNER / MEMBER / VIEWER")
        String role) {
}
