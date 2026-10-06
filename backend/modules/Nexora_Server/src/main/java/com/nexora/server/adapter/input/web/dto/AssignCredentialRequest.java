package com.nexora.server.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 绑定 / 解绑凭据的请求体（{@code PUT /api/v1/servers/{serverId}/credential}）。
 *
 * <p>⚠️ {@code credentialId = null} 表示<strong>解绑</strong>。
 * <p>这与 {@code PATCH} 的语义不同：这里是 {@code PUT}（整体替换），
 * 因此 {@code null} 就是「解绑」而不是「不改」。
 *
 * <p>⚠️ {@code version} 的 {@code @NotNull} 理由见
 * {@link UpdateServerRequest}：缺少它应当是 <strong>400</strong>（请求不完整），
 * 而不是 <strong>409</strong>（状态冲突）—— 后者会误导用户去「刷新重试」。
 *
 * @param credentialId 凭据标识，{@code null} 表示解绑
 * @param version      乐观锁版本（**必填**）
 */
public record AssignCredentialRequest(
        Long credentialId,
        @NotNull(message = "缺少版本号（乐观锁需要它）")
        Long version) {
}
