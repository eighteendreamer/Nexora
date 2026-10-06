package com.nexora.server.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 轮换凭据的请求体（{@code POST /api/v1/server-credentials/{id}/rotate}）。
 *
 * <p>⚠️ {@code plaintext} 同样是明文，纪律见
 * {@link CreateServerCredentialRequest}。
 *
 * <p>⚠️ {@code version} 的 {@code @NotNull} 理由见
 * {@link UpdateServerRequest}：缺少它应当是 <strong>400</strong>（请求不完整），
 * 而不是 <strong>409</strong>（状态冲突）。
 *
 * @param version   乐观锁版本（**必填**）
 * @param plaintext 新的明文
 * @param publicKey 新的公钥行（{@code SSH_KEY} 必填）
 */
public record RotateServerCredentialRequest(
        @NotNull(message = "缺少版本号（乐观锁需要它）")
        Long version,
        @NotBlank(message = "凭据内容不能为空")
        String plaintext,
        String publicKey) {
}
