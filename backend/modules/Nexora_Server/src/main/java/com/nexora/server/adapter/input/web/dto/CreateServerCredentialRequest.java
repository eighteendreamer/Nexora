package com.nexora.server.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新建凭据的请求体（{@code POST /api/v1/server-credentials}）。
 *
 * <h2>⚠️⚠️ {@code plaintext} 是<u>明文</u> —— 它只在本请求里存在一次</h2>
 * <p>服务拿到后<strong>立刻加密</strong>，之后丢弃。
 * <p>三条纪律（{@code 00-scope.md} §2.2）：
 * <ul>
 *   <li><strong>不写日志</strong>：本 record 的 {@code toString()} 会带上明文，
 *       因此<strong>绝不要把它拼进日志</strong>；</li>
 *   <li><strong>不进响应</strong>：响应里没有承载明文的字段；</li>
 *   <li><strong>不进审计</strong>：审计只有标识与类型。</li>
 * </ul>
 *
 * <h2>⚠️ {@code publicKey} 对 {@code SSH_KEY} 必填</h2>
 * <p>指纹从<strong>公钥</strong>算（OpenSSH 的指纹定义就是「公钥 blob 的 SHA-256」）。
 *
 * @param name      名称（租户内唯一）
 * @param type      类型（{@code SSH_KEY} / {@code PASSWORD}）
 * @param plaintext 明文（私钥 PEM 或密码）
 * @param publicKey 公钥行（{@code SSH_KEY} 必填）
 */
public record CreateServerCredentialRequest(
        @NotBlank(message = "凭据名称不能为空")
        @Size(max = 64, message = "凭据名称不能超过 64 个字符")
        String name,

        @NotBlank(message = "凭据类型不能为空")
        String type,

        @NotBlank(message = "凭据内容不能为空")
        String plaintext,

        String publicKey) {
}
