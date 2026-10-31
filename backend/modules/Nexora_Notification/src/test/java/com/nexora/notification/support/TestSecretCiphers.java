package com.nexora.notification.support;

import com.nexora.core.security.secret.SecretCipher;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 测试用的 {@link SecretCipher} 与 {@link ObjectProvider}（{@code OPEN-DECISIONS.md} O-49）。
 *
 * <h2>⚠️ 为什么是「可逆直通」而不是真的 AES</h2>
 * <p>被测的是<strong>「密文有没有被解开并用于认证」</strong>，不是 AES 本身
 * （那是 {@code AesGcmSecretCipherTest} 的事）。真 AES 会让测试依赖主密钥环境变量，
 * 而「忘了配主密钥 → 测试红」这种失败与被测行为无关。
 *
 * <p>⚠️ 但<strong>形状必须真</strong>：加密结果以 {@code v1:} 开头 —— 库层的
 * {@code ck_notification_provider_secret_shape} 就按这个形状判，
 * 直通实现若不加前缀，集成测试会在写库时撞 CHECK（而那时报错看起来像「业务写错了」）。
 */
public final class TestSecretCiphers {

    /** 可逆直通：{@code encrypt} 加前缀，{@code decrypt} 去掉前缀。 */
    public static final SecretCipher REVERSIBLE = new SecretCipher() {

        @Override
        public String encrypt(String plaintext) {
            return "v1:" + plaintext;
        }

        @Override
        public String decrypt(String ciphertext) {
            if (!ciphertext.startsWith("v1:")) {
                throw new com.nexora.core.security.secret.SecretCipherException("密文格式非法");
            }
            return ciphertext.substring(3);
        }

        @Override
        public String currentKeyVersion() {
            return "v1";
        }
    };

    private TestSecretCiphers() {
    }

    /**
     * 提供一个可用的加解密器。
     *
     * @param cipher 实现
     * @return {@code ObjectProvider}
     */
    public static ObjectProvider<SecretCipher> provider(SecretCipher cipher) {
        return new FixedProvider(cipher);
    }

    /**
     * 提供「主密钥未配置」。
     *
     * @return {@code ObjectProvider}（{@code getIfAvailable()} 返回 {@code null}）
     */
    public static ObjectProvider<SecretCipher> absent() {
        return new FixedProvider(null);
    }

    /** 固定返回一个实例（或 {@code null}）的 provider。 */
    private static final class FixedProvider implements ObjectProvider<SecretCipher> {

        private final SecretCipher cipher;

        private FixedProvider(SecretCipher cipher) {
            this.cipher = cipher;
        }

        @Override
        public SecretCipher getObject() {
            if (cipher == null) {
                throw new org.springframework.beans.factory.NoSuchBeanDefinitionException(SecretCipher.class);
            }
            return cipher;
        }

        @Override
        public SecretCipher getIfAvailable() {
            return cipher;
        }
    }
}
