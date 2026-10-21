package com.nexora.ai.infrastructure;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.ai.domain.repository.AiSecretPort;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.secret.SecretCipher;
import com.nexora.core.security.secret.SecretCipherException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 密钥加解密适配器（包装 Core 的 {@link SecretCipher}）。
 *
 * <h2>⚠️⚠️ 本模块<b>不</b>自己声明 {@code SecretCipher} bean</h2>
 * <p>M10 的 {@code ModuleConfiguration} 已经声明了一个（实测：全仓只有那一处）。
 * 再声明一个会让**所有按类型注入** {@code SecretCipher} 的地方变成**二义**
 * （包括 M10 自己 —— 它会在启动时失败，而报错信息指向「有 2 个候选 bean」，
 * 与「谁加的」很难联系起来）。
 * → 本模块用 {@link ObjectProvider} **取现成的**；没有时 **fail-closed**（不是降级成明文）。
 *
 * <h2>⚠️ 没有主密钥时为什么必须失败</h2>
 * <p>若降级成「明文存列」，那一行数据从此就是**明文密钥**，而调用方不会察觉
 * （{@code MEMORY.md} 4.3：不可逆操作不能在没有完整信息时执行）。
 */
@Component("aiSecretAdapter")
public class AiSecretAdapter implements AiSecretPort {

    private final ObjectProvider<SecretCipher> cipherProvider;

    /**
     * 构造。
     *
     * @param cipherProvider Core 的加解密器（可选依赖）
     */
    public AiSecretAdapter(ObjectProvider<SecretCipher> cipherProvider) {
        this.cipherProvider = cipherProvider;
    }

    @Override
    public String encrypt(String plaintext) {
        return requireCipher().encrypt(plaintext);
    }

    @Override
    public String decrypt(String ciphertext) {
        try {
            return requireCipher().decrypt(ciphertext);
        } catch (SecretCipherException broken) {
            // ⚠️ 密文损坏 / 换了主密钥 —— 用户改不了，且**不能**回退成「当作没有密钥」
            throw new NexoraException(
                    AiErrorCode.AI_PROVIDER_UNAVAILABLE,
                    "模型密钥无法解密（主密钥可能已轮换，请重新录入密钥）");
        }
    }

    private SecretCipher requireCipher() {
        SecretCipher cipher = cipherProvider.getIfAvailable();
        if (cipher == null) {
            throw new NexoraException(
                    AiErrorCode.AI_PROVIDER_UNAVAILABLE,
                    "平台未配置主密钥（NEXORA_SECRET_MASTER_KEY），无法保存或使用模型密钥");
        }
        return cipher;
    }
}
