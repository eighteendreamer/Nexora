package com.nexora.notification.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.secret.SecretCipher;
import com.nexora.core.security.secret.SecretCipherException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Provider 凭据的加解密（{@code OPEN-DECISIONS.md} O-49）。
 *
 * <h2>⚠️⚠️ 本模块<b>不</b>自己声明 {@code SecretCipher} bean</h2>
 * <p>全仓只有 M10 的 {@code serverModuleConfiguration} 声明了它（bean 名
 * {@code nexoraSecretCipher}）。再声明一个会让<strong>所有按类型注入</strong>的地方
 * 变成二义 —— 包括 M10 自己，而报错信息只会说「有 2 个候选 bean」，
 * 与「谁加的」很难联系起来（M22 的 {@code AiSecretAdapter} 记过同一件事）。
 * → 这里用 {@link ObjectProvider} <strong>取现成的</strong>；没有时 <strong>fail-closed</strong>。
 *
 * <h2>⚠️ 没有主密钥时为什么必须失败，而不是「先存明文」</h2>
 * <p>降级成明文列的那一行数据，从此就是<strong>永久明文密钥</strong>，
 * 而调用方不会察觉（界面显示「已配置」）。这不是「暂时的不便」，
 * 是一次不可逆的泄漏（实施文档 §57 的第一条禁令）。
 *
 * <h2>⚠️ 解密失败也不能降级成「当作没有凭据」</h2>
 * <p>那会让「配了认证」变成<strong>匿名裸连</strong>，而投递结果是成功的。
 */
@Component
public class ProviderSecretCodec {

    private final ObjectProvider<SecretCipher> cipherProvider;

    /**
     * 构造。
     *
     * @param cipherProvider Core 的加解密器（可选依赖）
     */
    public ProviderSecretCodec(ObjectProvider<SecretCipher> cipherProvider) {
        this.cipherProvider = cipherProvider;
    }

    /**
     * 加密明文口令。
     *
     * @param plaintext 明文（调用方已保证非空）
     * @return 密文（形如 {@code v1:base64}）
     * @throws NexoraException 主密钥未配置 / 加密失败
     */
    public String encrypt(String plaintext) {
        try {
            return requireCipher().encrypt(plaintext);
        } catch (SecretCipherException broken) {
            throw new NexoraException(
                    ErrorCode.CONFLICT, "凭据加密失败（主密钥可能配置有误），未保存");
        }
    }

    /**
     * 解密。
     *
     * @param ciphertext 密文
     * @return 明文
     * @throws NexoraException 主密钥未配置 / 密文损坏
     */
    public String decrypt(String ciphertext) {
        try {
            return requireCipher().decrypt(ciphertext);
        } catch (SecretCipherException broken) {
            throw new NexoraException(
                    ErrorCode.CONFLICT, "凭据无法解密（主密钥可能已轮换，请重新录入口令）");
        }
    }

    /**
     * 取加解密器。
     *
     * @return 加解密器
     * @throws NexoraException 主密钥未配置
     */
    private SecretCipher requireCipher() {
        SecretCipher cipher = cipherProvider.getIfAvailable();
        if (cipher == null) {
            throw new NexoraException(
                    ErrorCode.MODULE_DISABLED,
                    "平台主密钥未就绪（NEXORA_SECRET_MASTER_KEY），无法保存或使用渠道凭据");
        }
        return cipher;
    }
}
