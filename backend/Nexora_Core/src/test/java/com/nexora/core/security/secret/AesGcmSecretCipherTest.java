package com.nexora.core.security.secret;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link AesGcmSecretCipher} 的单元测试。
 *
 * <p>覆盖三类：<strong>往返</strong>、<strong>fail-fast</strong>、
 * <strong>篡改检测</strong>。
 *
 * <p>⚠️ 其中「同一条明文两次加密的密文不同」这一条<strong>不是可有可无的</strong>：
 * 它是 nonce 随机性的<strong>唯一</strong>可观察证据。
 * 若 nonce 被写成固定值（或用了 {@code java.util.Random} 之外的常量），
 * 往返测试<strong>仍然全绿</strong>，而 GCM 的安全性已经完全丧失。
 */
class AesGcmSecretCipherTest {

    /** 一个合法的 32 字节主密钥（Base64）。 */
    private static final String MASTER_KEY =
            Base64.getEncoder().encodeToString(new byte[32]);

    /**
     * 造一个 cipher。
     *
     * @param key     主密钥（Base64）
     * @param version 密钥版本
     * @return 实例
     */
    private static AesGcmSecretCipher cipher(String key, String version) {
        SecretCipherProperties properties = new SecretCipherProperties();
        properties.setMasterKey(key);
        properties.setKeyVersion(version);
        return new AesGcmSecretCipher(properties);
    }

    @Test
    @DisplayName("往返：含中文 / 换行 / 特殊字符的明文原样还原")
    void 往返() {
        AesGcmSecretCipher cipher = cipher(MASTER_KEY, "v1");
        // ⚠️ 刻意含 SSH 私钥与密码里会出现的字符
        String plaintext = "-----BEGIN OPENSSH PRIVATE KEY-----\n"
                + "b3BlbnNzaC1rZXktdjEAAAAABG5vbmUAAAAEbm9uZQAAAAAAAAAB\n"
                + "P@ss\\word\"quoted\"\t制表符\n"
                + "-----END OPENSSH PRIVATE KEY-----";

        String encrypted = cipher.encrypt(plaintext);

        assertThat(encrypted).startsWith("v1:");
        assertThat(cipher.decrypt(encrypted)).isEqualTo(plaintext);
    }

    @Test
    @DisplayName("⚠️ 同一条明文两次加密的密文不同（nonce 随机性的唯一证据）")
    void nonce随机() {
        AesGcmSecretCipher cipher = cipher(MASTER_KEY, "v1");
        String plaintext = "same-password";

        String first = cipher.encrypt(plaintext);
        String second = cipher.encrypt(plaintext);

        assertThat(first).as("nonce 必须每次随机").isNotEqualTo(second);
        assertThat(cipher.decrypt(first)).isEqualTo(plaintext);
        assertThat(cipher.decrypt(second)).isEqualTo(plaintext);
    }

    @Test
    @DisplayName("currentKeyVersion 返回配置的版本")
    void 当前版本() {
        assertThat(cipher(MASTER_KEY, "v3").currentKeyVersion()).isEqualTo("v3");
        assertThat(cipher(MASTER_KEY, null).currentKeyVersion())
                .as("未配置时默认 v1")
                .isEqualTo("v1");
        assertThat(cipher(MASTER_KEY, "  ").currentKeyVersion()).isEqualTo("v1");
    }

    @Test
    @DisplayName("⚠️ 主密钥缺失时构造失败（fail-fast，不降级为明文）")
    void 主密钥缺失时失败() {
        assertThatThrownBy(() -> cipher(null, "v1"))
                .as("null")
                .isInstanceOf(SecretCipherException.class)
                .hasMessageContaining("NEXORA_SECRET_MASTER_KEY");
        assertThatThrownBy(() -> cipher("", "v1"))
                .as("空串")
                .isInstanceOf(SecretCipherException.class);
        assertThatThrownBy(() -> cipher("   ", "v1"))
                .as("全空白")
                .isInstanceOf(SecretCipherException.class);
    }

    @Test
    @DisplayName("主密钥不是合法 Base64 或长度不对时构造失败")
    void 主密钥格式校验() {
        assertThatThrownBy(() -> cipher("!!!not-base64!!!", "v1"))
                .isInstanceOf(SecretCipherException.class)
                .hasMessageContaining("Base64");

        String tooShort = Base64.getEncoder().encodeToString(new byte[16]);
        assertThatThrownBy(() -> cipher(tooShort, "v1"))
                .as("AES-128 长度不接受（必须 256 位）")
                .isInstanceOf(SecretCipherException.class)
                .hasMessageContaining("32 字节");

        String tooLong = Base64.getEncoder().encodeToString(new byte[64]);
        assertThatThrownBy(() -> cipher(tooLong, "v1"))
                .isInstanceOf(SecretCipherException.class);
    }

    @Test
    @DisplayName("明文为空时被拒")
    void 明文为空() {
        AesGcmSecretCipher cipher = cipher(MASTER_KEY, "v1");
        assertThatThrownBy(() -> cipher.encrypt(null))
                .isInstanceOf(SecretCipherException.class);
        assertThatThrownBy(() -> cipher.encrypt(""))
                .isInstanceOf(SecretCipherException.class);
    }

    @Test
    @DisplayName("⚠️ 篡改密文 → 解密失败（GCM 认证标签生效）")
    void 篡改密文被拒() {
        AesGcmSecretCipher cipher = cipher(MASTER_KEY, "v1");
        String encrypted = cipher.encrypt("secret-value");

        // ⚠️ 改 Base64 体的**中间**一个字符 —— 不能改最后一个：
        //    最后一个字符的低位是**填充位**，改了会让 Base64 本身非法，
        //    于是失败在「格式解析」而不是「完整性校验」，测不到 GCM 的 tag。
        //    本用例要测的**正是** tag，所以必须让篡改后的串仍是合法 Base64。
        int bodyStart = 3;
        int middle = bodyStart + (encrypted.length() - bodyStart) / 2;
        char original = encrypted.charAt(middle);
        char swapped = original == 'A' ? 'B' : 'A';
        String tampered = encrypted.substring(0, middle) + swapped + encrypted.substring(middle + 1);

        assertThatThrownBy(() -> cipher.decrypt(tampered))
                .isInstanceOf(SecretCipherException.class)
                .hasMessageContaining("完整性");
    }

    @Test
    @DisplayName("⚠️ 用另一个主密钥解密 → 失败（且不泄露明文）")
    void 错误主密钥() {
        AesGcmSecretCipher one = cipher(MASTER_KEY, "v1");
        String otherKey = Base64.getEncoder().encodeToString(
                "another-32-byte-master-key-12345".getBytes());
        AesGcmSecretCipher two = cipher(otherKey, "v1");

        String encrypted = one.encrypt("secret-value");

        assertThatThrownBy(() -> two.decrypt(encrypted))
                .isInstanceOf(SecretCipherException.class);
    }

    @Test
    @DisplayName("密钥版本不匹配时报专门的错（便于区分「配置问题」与「数据损坏」）")
    void 版本不匹配() {
        AesGcmSecretCipher v1 = cipher(MASTER_KEY, "v1");
        AesGcmSecretCipher v2 = cipher(MASTER_KEY, "v2");

        String encrypted = v1.encrypt("secret-value");

        assertThatThrownBy(() -> v2.decrypt(encrypted))
                .isInstanceOf(SecretCipherException.class)
                .hasMessageContaining("密钥版本不匹配");
    }

    @Test
    @DisplayName("⚠️ 密文串里不含明文（防「忘了加密」）")
    void 密文不含明文() {
        AesGcmSecretCipher cipher = cipher(MASTER_KEY, "v1");
        String plaintext = "plain-password-abc123";

        String encrypted = cipher.encrypt(plaintext);

        assertThat(encrypted).doesNotContain(plaintext);
        assertThat(encrypted).doesNotContain("plain-password");
        assertThat(encrypted).doesNotContain("abc123");
    }

    @Test
    @DisplayName("⚠️ 异常 message 不含明文（它会被写进日志）")
    void 异常不含明文() {
        AesGcmSecretCipher cipher = cipher(MASTER_KEY, "v1");
        String plaintext = "super-secret-value";

        String encrypted = cipher.encrypt(plaintext);
        int middle = 3 + (encrypted.length() - 3) / 2;
        char original = encrypted.charAt(middle);
        char swapped = original == 'A' ? 'B' : 'A';
        String tampered = encrypted.substring(0, middle) + swapped + encrypted.substring(middle + 1);

        assertThatThrownBy(() -> cipher.decrypt(tampered))
                .hasMessageNotContaining(plaintext)
                .hasMessageNotContaining("super-secret");
    }
}
