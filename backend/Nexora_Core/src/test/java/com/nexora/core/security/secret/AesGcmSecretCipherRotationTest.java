package com.nexora.core.security.secret;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 主密钥<b>轮换</b>：旧密文必须还能解（多版本密钥环）。
 *
 * <h2>这个测试对应的问题（O-70）</h2>
 *
 * <p>2026-11-03 实测：e2e 库 108 条凭据的 {@code key_version} 全是 {@code v1}，
 * 而主密钥换过 —— 于是 GCM 认证失败，心跳报「凭据解密失败（密文损坏或主密钥版本不匹配）」，
 * <b>106 台服务器全部 OFFLINE</b>。
 *
 * <p>当时的实现只有<b>一把</b>密钥 + <b>一个</b>版本号，而且版本不等就<b>直接拒绝</b>：
 *
 * <pre>
 *   private final SecretKey masterKey;   // 只有一把
 *   private final String keyVersion;     // 只有一个版本
 *   if (!keyVersion.equals(parsed.keyVersion())) throw ...
 * </pre>
 *
 * <p>更糟的是那句报错写着「<b>旧密钥需保留以便解密</b>」——
 * 而 {@code SecretCipherProperties} 里<b>根本没有地方放旧密钥</b>。
 * 也就是说：<b>报错指引了一个不存在的配置项</b>。
 *
 * <h2>修法</h2>
 *
 * <p>加 {@code nexora.secret.previous-keys.<版本号>}：<b>只用于解密</b>。
 * 轮换时把旧密钥挪进去、{@code master-key} 换成新的、{@code key-version} 改成新版本号
 * —— 新旧密文同时可用，<b>不需要停机重加密</b>。
 *
 * <p>⚠️ 不配 {@code previous-keys} 时行为与「单密钥」完全一致（向后兼容）。
 */
class AesGcmSecretCipherRotationTest {

    /** 旧密钥（v1 时期用的）。 */
    private static final String OLD_KEY = Base64.getEncoder().encodeToString(filled(0x11));

    /** 新密钥（轮换后用的）。 */
    private static final String NEW_KEY = Base64.getEncoder().encodeToString(filled(0x22));

    /**
     * 造一个固定内容的 32 字节密钥。
     *
     * @param value 填充值
     * @return 32 字节数组
     */
    private static byte[] filled(int value) {
        byte[] key = new byte[32];
        java.util.Arrays.fill(key, (byte) value);
        return key;
    }

    /**
     * 造一个 cipher。
     *
     * @param masterKey    当前主密钥
     * @param keyVersion   当前版本号
     * @param previousKeys 旧密钥表（可为空）
     * @return 实例
     */
    private static AesGcmSecretCipher cipher(
            String masterKey, String keyVersion, Map<String, String> previousKeys) {
        SecretCipherProperties properties = new SecretCipherProperties();
        properties.setMasterKey(masterKey);
        properties.setKeyVersion(keyVersion);
        properties.setPreviousKeys(previousKeys);
        return new AesGcmSecretCipher(properties);
    }

    @Test
    @DisplayName("⚠️ 轮换后旧密文仍能解密（旧密钥在 previous-keys 里）")
    void 轮换后旧密文仍可解() {
        // ① 用「旧配置」加密
        String ciphertext = cipher(OLD_KEY, "v1", Map.of()).encrypt("ssh-password-旧");
        assertThat(ciphertext).as("密文头带版本号，这是轮换可行的前提").startsWith("v1:");

        // ② 轮换成新密钥，旧密钥挪进 previous-keys
        Map<String, String> previous = new LinkedHashMap<>();
        previous.put("v1", OLD_KEY);
        AesGcmSecretCipher rotated = cipher(NEW_KEY, "v2", previous);

        // ③ 旧密文必须还能解 —— 这是整个方案的意义
        assertThat(rotated.decrypt(ciphertext))
                .as("旧密钥只用于解密，必须能把 v1 的密文解开")
                .isEqualTo("ssh-password-旧");

        // ④ 新加密走新版本
        String fresh = rotated.encrypt("ssh-password-新");
        assertThat(fresh).startsWith("v2:");
        assertThat(rotated.decrypt(fresh)).isEqualTo("ssh-password-新");
    }

    @Test
    @DisplayName("⚠️ 版本既非当前、也不在 previous-keys → 报错必须指出<u>该配哪个键</u>")
    void 未知版本报错要给出配置指引() {
        String ciphertext = cipher(OLD_KEY, "v1", Map.of()).encrypt("x");
        AesGcmSecretCipher rotated = cipher(NEW_KEY, "v2", Map.of());

        assertThatThrownBy(() -> rotated.decrypt(ciphertext))
                .isInstanceOf(SecretCipherException.class)
                // ⚠️ 旧实现只写「旧密钥需保留以便解密」——**没有告诉人放哪里**。
                //    这条断言钉住「报错必须可行动」。
                .hasMessageContaining("previous-keys")
                .hasMessageContaining("v1")
                .hasMessageContaining("v2");
    }

    @Test
    @DisplayName("不配 previous-keys 时行为与单密钥一致（向后兼容）")
    void 不配旧密钥时行为不变() {
        AesGcmSecretCipher single = cipher(OLD_KEY, "v1", Map.of());
        String ciphertext = single.encrypt("legacy");

        assertThat(single.decrypt(ciphertext)).isEqualTo("legacy");
        assertThat(single.currentKeyVersion()).isEqualTo("v1");
    }

    @Test
    @DisplayName("⚠️ previous-keys 里出现与当前版本同名的键 → 构造时就报错（配置歧义）")
    void 旧密钥表不得与当前版本同名() {
        Map<String, String> conflicting = new LinkedHashMap<>();
        conflicting.put("v2", OLD_KEY);

        // 同名意味着「同一版本有两把密钥」，加密/解密该用哪把没有答案 ——
        // 静默取其中一个会让一半密文解不开，而那时已经很难查了。
        assertThatThrownBy(() -> cipher(NEW_KEY, "v2", conflicting))
                .isInstanceOf(SecretCipherException.class)
                .hasMessageContaining("v2");
    }
}
