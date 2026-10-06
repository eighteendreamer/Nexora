package com.nexora.server.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 更新服务器的请求体（{@code PATCH /api/v1/servers/{serverId}}）。
 *
 * <h2>⚠️ {@code PATCH} 语义：{@code null} 是「不改」，不是「清空」</h2>
 * <p>要清空一个字段必须显式传 {@code clearXxx = true}。
 * <p><strong>写错的后果</strong>（两者都不报错）：
 * 把「没动」当成「清空」→ 用户只改名称，描述被<strong>静默删掉</strong>；
 * 把「清空」当成「没动」→ 用户删掉描述后保存，描述<strong>又回来了</strong>。
 *
 * <h2>⚠️ {@code version} 必须带 {@code @NotNull}</h2>
 * <p>它在 {@link com.nexora.server.application.command.UpdateServerCommand} 里是
 * <strong>原始类型 {@code long}</strong> —— 若这里不加校验，JSON 里缺字段会被 Jackson
 * 静默填成 <strong>0</strong>，再走「版本不匹配」分支报 <strong>409</strong>
 * 并提示「服务器已被他人修改，请刷新后重试」——
 * <strong>而根本没有人修改过，只是客户端漏传了字段</strong>。
 * <p>加上 {@code @NotNull} 后，缺字段由框架在进控制器之前拦下，返回
 * <strong>400</strong>（「请求不完整」而不是「状态冲突」，见 {@code 04-api-contract.md}）。
 *
 * @param version          乐观锁版本（**必填**）
 * @param name             新名称，{@code null} 表示不改
 * @param host             新地址，{@code null} 表示不改
 * @param port             新端口，{@code null} 表示不改
 * @param sshUser          新用户，{@code null} 表示不改
 * @param credentialId     新凭据标识，{@code null} 表示不改
 * @param clearCredential  是否解绑凭据
 * @param groupId          新分组标识，{@code null} 表示不改
 * @param clearGroup       是否清空分组
 * @param environment      新环境，{@code null} 表示不改
 * @param description      新描述，{@code null} 表示不改
 * @param clearDescription 是否清空描述
 */
public record UpdateServerRequest(
        @NotNull(message = "缺少版本号（乐观锁需要它）")
        Long version,
        @Size(max = 128, message = "服务器名称不能超过 128 个字符")
        String name,
        @Size(max = 253, message = "服务器地址不能超过 253 个字符")
        String host,
        Integer port,
        @Size(max = 64, message = "SSH 用户名不能超过 64 个字符")
        String sshUser,
        Long credentialId,
        Boolean clearCredential,
        Long groupId,
        Boolean clearGroup,
        String environment,
        @Size(max = 2000, message = "描述不能超过 2000 个字符")
        String description,
        Boolean clearDescription) {
}
