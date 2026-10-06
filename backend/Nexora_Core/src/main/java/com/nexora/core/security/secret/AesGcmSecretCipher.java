package com.nexora.core.security.secret;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * AES-256-GCM 实现（<strong>平台唯一的凭据加解密实现</strong>）。
 *
 * <h2>为什么是 GCM 而不是 CBC</h2>
 * <p>OWASP Cryptographic Storage Cheat Sheet 原文：
 * 「Where available, <strong>authenticated modes</strong> should always be used…
 * The most commonly used authenticated modes are <strong>GCM</strong> and CCM,
 * which should be used as a <strong>first preference</strong>.」
 *
 * <p>CBC 只提供机密性，<strong>不提供完整性</strong> —— 密文被篡改时
 * 解密会「成功」并返回一段垃圾，而那看起来像「密码错了」。
 * GCM 的认证标签让篡改<strong>在解密时立刻失败</strong>。
 *
 * <h2>⚠️ nonce 绝不可重用（GCM 的致命陷阱）</h2>
 * <p>GCM = CTR 模式 + GMAC 认证。<strong>同一密钥下重用 nonce 会导致</strong>：
 * <ol>
 *   <li><strong>认证密钥 H 暴露</strong> → 攻击者可<strong>伪造任意消息的 tag</strong>；</li>
 *   <li>两条明文<strong>异或泄露</strong>。</li>
 * </ol>
 * <p>因此 nonce <strong>必须</strong>用 {@link SecureRandom} 生成。
 * OWASP 明确点名：Java 中<strong>禁用</strong> {@code Math.random()} /
 * {@code java.util.Random} / {@code ThreadLocalRandom}。
 *
 * <p>12 字节随机 nonce 在「同一密钥下加密 2^32 次」时碰撞概率仍可忽略 ——
 * 而凭据表<strong>远不到</strong>这个量级。因此<strong>不做 nonce 计数器</strong>
 * （计数器需要持久化状态，而随机 12 字节已足够）。
 *
 * <h2>密钥与密文分离存储</h2>
 * <p>OWASP 原文：「Where possible, encryption keys should be stored in a
 * <strong>separate location</strong> from encrypted data… if the data is stored
 * in a database, the keys should be stored in the filesystem.」
 * <p>本实现的落点：密文在 {@code infra.server_credential}（数据库），
 * 主密钥在<strong>环境变量</strong>（不在数据库）。
 */
public class AesGcmSecretCipher implements SecretCipher {

    /** 算法名。 */
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";

    /** 密钥算法。 */
    private static final String KEY_ALGORITHM = "AES";

    /** GCM 认证标签的位长度（128 位 = 16 字节）。 */
    private static final int TAG_BIT_LENGTH = SecretFormat.TAG_LENGTH * 8;

    /** 主密钥的字节长度（AES-256）。 */
    private static final int MASTER_KEY_BYTES = 32;

    /** nonce 生成器（<strong>必须</strong>是 CSPRNG）。 */
    private final SecureRandom random = new SecureRandom();

    /** 主密钥。 */
    private final SecretKey masterKey;

    /** 当前密钥版本。 */
    private final String keyVersion;

    /**
     * 构造。
     *
     * <p>⚠️ <strong>主密钥缺失或长度不对时立刻抛错（fail-fast）</strong>，
     * 不降级为明文 —— 降级会让「忘记配密钥」变成静默的明文存储。
     *
     * @param properties 配置
     * @throws SecretCipherException 主密钥缺失、Base64 非法、或长度不是 32 字节
     */
    public AesGcmSecretCipher(SecretCipherProperties properties) {
        String raw = properties.getMasterKey();
        if (raw == null || raw.isBlank()) {
            throw new SecretCipherException(
                    "缺少主密钥：请设置环境变量 NEXORA_SECRET_MASTER_KEY"
                            + "（Base64 编码的 32 字节）。本应用不会降级为明文存储");
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(raw.trim());
        } catch (IllegalArgumentException ex) {
            throw new SecretCipherException("主密钥不是合法的 Base64", ex);
        }
        if (decoded.length != MASTER_KEY_BYTES) {
            throw new SecretCipherException(
                    "主密钥长度必须为 " + MASTER_KEY_BYTES + " 字节（AES-256），实际："
                            + decoded.length);
        }
        this.masterKey = new SecretKeySpec(decoded, KEY_ALGORITHM);
        String version = properties.getKeyVersion();
        this.keyVersion = (version == null || version.isBlank()) ? "v1" : version.trim();
    }

    @Override
    public String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) {
            throw new SecretCipherException("明文不能为空");
        }
        byte[] nonce = new byte[SecretFormat.NONCE_LENGTH];
        // ⚠️ 必须用 SecureRandom —— 见类注释的「nonce 绝不可重用」
        random.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, masterKey, new GCMParameterSpec(TAG_BIT_LENGTH, nonce));
            byte[] payload = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return SecretFormat.encode(keyVersion, nonce, payload);
        } catch (GeneralSecurityException ex) {
            // ⚠️ message 不含明文；cause 仅供本地排障（不得直接输出其 message）
            throw new SecretCipherException("加密失败", ex);
        }
    }

    @Override
    public String decrypt(String ciphertext) {
        SecretFormat.Parsed parsed = SecretFormat.parse(ciphertext);
        if (!keyVersion.equals(parsed.keyVersion())) {
            // 密钥版本不匹配是「配置问题」而不是「数据损坏」，因此单独一句
            throw new SecretCipherException(
                    "密钥版本不匹配：密文为 " + parsed.keyVersion()
                            + "，当前主密钥为 " + keyVersion + "（旧密钥需保留以便解密）");
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, masterKey,
                    new GCMParameterSpec(TAG_BIT_LENGTH, parsed.nonce()));
            byte[] plain = cipher.doFinal(parsed.payload());
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException ex) {
            // ⚠️ 认证失败（密文/nonce/tag 被篡改，或密钥不对）统一成这一句：
            //    不区分具体原因，避免给攻击者提供 oracle
            throw new SecretCipherException("解密失败：密文完整性校验未通过", ex);
        }
    }

    @Override
    public String currentKeyVersion() {
        return keyVersion;
    }
}
