package com.nexora.server.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 登记服务器的请求体（{@code POST /api/v1/servers}）。
 *
 * <p>⚠️ <strong>没有 {@code onlineStatus}</strong> —— 它是观测结果，不是用户能设的
 * （{@code 00-scope.md} §1.4）。
 *
 * @param name         名称（租户内唯一）
 * @param host         地址
 * @param port         SSH 端口，可为 {@code null}（默认 22）
 * @param sshUser      SSH 用户名
 * @param credentialId 凭据标识，可为 {@code null}
 * @param groupId      分组标识，可为 {@code null}
 * @param environment  环境（{@code DEV} / {@code STAGING} / {@code PROD}），可为 {@code null}
 * @param description  描述，可为 {@code null}
 * @param tagIds       标签标识，可为 {@code null}
 */
public record CreateServerRequest(
        @NotBlank(message = "服务器名称不能为空")
        @Size(max = 128, message = "服务器名称不能超过 128 个字符")
        String name,

        @NotBlank(message = "服务器地址不能为空")
        @Size(max = 253, message = "服务器地址不能超过 253 个字符")
        String host,

        Integer port,

        @NotBlank(message = "SSH 用户名不能为空")
        @Size(max = 64, message = "SSH 用户名不能超过 64 个字符")
        String sshUser,

        Long credentialId,
        Long groupId,
        String environment,
        @Size(max = 2000, message = "描述不能超过 2000 个字符")
        String description,
        List<Long> tagIds) {
}
