package com.nexora.ai.domain.repository;

/**
 * 密钥加解密端口（本模块对 Core {@code SecretCipher} 的<b>唯一</b>依赖面）。
 *
 * <h2>⚠️ 为什么领域层不直接调 {@code SecretCipher}</h2>
 * <p>与 M10 的 {@code ServerSecretPort} 同一理由：领域层直接 import Core 的
 * {@code com.nexora.core.security.secret} 会让领域依赖一个**会演进的安全包**
 * （换算法、换密钥版本都要改领域）。
 * 端口只有一个职责：把明文换成密文、把密文换回明文。
 */
public interface AiSecretPort {

    /**
     * 加密。
     *
     * @param plaintext 明文
     * @return 密文（{@code v1:base64(...)}）
     * @throws com.nexora.core.common.exception.NexoraException 平台未配置主密钥（fail-closed）
     */
    String encrypt(String plaintext);

    /**
     * 解密。
     *
     * @param ciphertext 密文
     * @return 明文
     * @throws com.nexora.core.common.exception.NexoraException 平台未配置主密钥 / 密文损坏
     */
    String decrypt(String ciphertext);
}
