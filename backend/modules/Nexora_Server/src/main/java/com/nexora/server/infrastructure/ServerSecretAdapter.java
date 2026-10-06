package com.nexora.server.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.secret.SecretCipher;
import com.nexora.core.security.secret.SecretCipherException;
import com.nexora.server.domain.ServerErrorCode;
import com.nexora.server.domain.model.CredentialType;
import com.nexora.server.domain.repository.ServerSecretPort;
import com.nexora.server.domain.service.ServerCredentialPolicy;
import org.springframework.stereotype.Component;

/**
 * {@link ServerSecretPort} 的<strong>唯一实现</strong>（在基础设施层）。
 *
 * <h2>⚠️ 全仓只有这一个类持有「解密后的明文」</h2>
 * <p>因此「明文在哪」这个问题的答案是<strong>可枚举的</strong> ——
 * 它只在本类的 {@link #decrypt(String, String)} 的返回值里出现，
 * 且调用方必须<strong>立刻用掉并丢弃</strong>。
 *
 * <p>架构测试断言「只有本包能 import {@code SecretCipher}」
 * （{@code 09-test-plan.md} §4 的用例 224）。
 *
 * <h2>⚠️ 本类不做任何缓存</h2>
 * <p>缓存明文会让「明文在内存里活了多久」变成<strong>不可控的</strong>。
 * 每次连接取一次、用完即弃 —— 代价是一次 AES-GCM 解密（微秒级），
 * 而连接本身是毫秒级的。
 *
 * <h2>⚠️ 异常消息不含明文与密文</h2>
 * <p>§57 禁止 Secrets 进日志。本类的所有异常消息只描述<strong>失败类别</strong>。
 */
@Component
public class ServerSecretAdapter implements ServerSecretPort {

    private final SecretCipher secretCipher;

    /**
     * 构造。
     *
     * @param secretCipher Core 的加解密实现
     */
    public ServerSecretAdapter(SecretCipher secretCipher) {
        this.secretCipher = secretCipher;
    }

    @Override
    public String decrypt(String ciphertext, String keyVersion) {
        try {
            return secretCipher.decrypt(ciphertext);
        } catch (SecretCipherException ex) {
            // ⚠️ 转成模块错误码，但**不把 cause 的 message 拼进来** ——
            //    加密库的异常可能含输入片段（§57）
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_DECRYPT_FAILED,
                    "凭据解密失败（密文损坏或主密钥版本不匹配）");
        }
    }

    @Override
    public EncryptedSecret encrypt(String plaintext) {
        try {
            String ciphertext = secretCipher.encrypt(plaintext);
            // ⚠️ 密文与版本**必须一起返回** —— 调用方要把它们写到同一行的两列，
            //    因此它们不可能分叉（只有一个来源）
            return new EncryptedSecret(ciphertext, secretCipher.currentKeyVersion());
        } catch (SecretCipherException ex) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID, "凭据加密失败");
        }
    }

    @Override
    public void requireValidPlaintext(CredentialType type, String plaintext) {
        // 委托给领域服务 —— 格式规则只有一处实现
        ServerCredentialPolicy.requireValidPlaintext(type, plaintext);
    }
}
