package com.nexora.core.security.secret;

import java.util.Base64;

/**
 * 密文串的编解码（<strong>纯函数，不碰密钥</strong>）。
 *
 * <h2>格式</h2>
 * <pre>
 *   v&lt;keyVersion&gt;:&lt;base64(nonce || ciphertext || tag)&gt;
 * </pre>
 *
 * <table border="1">
 *   <caption>各部分的长度</caption>
 *   <tr><th>部分</th><th>长度</th><th>说明</th></tr>
 *   <tr><td>{@code v<keyVersion>:}</td><td>2–6 字符</td><td>自描述前缀，如 {@code v1:}</td></tr>
 *   <tr><td>{@code nonce}</td><td><strong>12 字节</strong></td>
 *       <td>NIST SP 800-38D 的推荐值；{@code SecureRandom} 生成</td></tr>
 *   <tr><td>{@code ciphertext}</td><td>与明文等长</td><td>AES-256-GCM</td></tr>
 *   <tr><td>{@code tag}</td><td><strong>16 字节</strong></td><td>GCM 认证标签</td></tr>
 * </table>
 *
 * <h2>为什么是单一自包含串，而不是三列</h2>
 * <p>OWASP Cryptographic Storage Cheat Sheet 原文：nonce 和 tag
 * <strong>不是机密</strong>，可安全地与密文一起存储；
 * 封装成单块能<strong>减少「忘记存某一部分」的错误</strong>，也便于整体版本化。
 * <p>三列方案需要保证三列<strong>始终一起读写</strong> ——
 * 而「nonce 列写了、tag 列忘了」是一个<strong>能存进去的坏状态</strong>。
 *
 * <h2>为什么密钥版本既在串里、又是一列</h2>
 * <p>串里的是<strong>自描述</strong>（解密时用，不依赖外部上下文）；
 * 列是给运维查「哪些行还用旧密钥」用的（{@code WHERE key_version <> 'v1'}）。
 * <p>⚠️ 这处冗余<strong>是安全的</strong>，因为两者由<strong>同一个返回值</strong>写入
 * （{@link SecretCipher#encrypt(String)} 的调用方同时写这两处），
 * 因此<strong>不可能分叉</strong> —— 分叉需要有人绕过 {@code encrypt()} 手工拼 SQL。
 * <p>判据：<em>冗余是否安全，取决于「有没有第二个写入点」</em>。
 */
public final class SecretFormat {

    /** nonce 长度（NIST SP 800-38D 推荐）。 */
    public static final int NONCE_LENGTH = 12;

    /** GCM 认证标签长度。 */
    public static final int TAG_LENGTH = 16;

    /** 版本前缀的分隔符。 */
    private static final char VERSION_SEPARATOR = ':';

    private SecretFormat() {
    }

    /**
     * 组装密文串。
     *
     * @param keyVersion 密钥版本（如 {@code v1}）
     * @param nonce      nonce，长度必须为 {@link #NONCE_LENGTH}
     * @param payload    密文 + tag（GCM 的 {@code doFinal} 输出）
     * @return 形如 {@code v1:base64(...)} 的串
     * @throws SecretCipherException 参数非法
     */
    public static String encode(String keyVersion, byte[] nonce, byte[] payload) {
        requireKeyVersion(keyVersion);
        if (nonce == null || nonce.length != NONCE_LENGTH) {
            throw new SecretCipherException(
                    "nonce 长度必须为 " + NONCE_LENGTH + " 字节，实际："
                            + (nonce == null ? "null" : nonce.length));
        }
        if (payload == null || payload.length < TAG_LENGTH) {
            throw new SecretCipherException(
                    "密文体长度不足（至少需含 " + TAG_LENGTH + " 字节的认证标签）");
        }
        byte[] combined = new byte[NONCE_LENGTH + payload.length];
        System.arraycopy(nonce, 0, combined, 0, NONCE_LENGTH);
        System.arraycopy(payload, 0, combined, NONCE_LENGTH, payload.length);
        return keyVersion + VERSION_SEPARATOR + Base64.getEncoder().encodeToString(combined);
    }

    /**
     * 解析密文串。
     *
     * @param ciphertext 密文串
     * @return 解析结果（版本 / nonce / 密文体）
     * @throws SecretCipherException 格式非法
     */
    public static Parsed parse(String ciphertext) {
        if (ciphertext == null || ciphertext.isBlank()) {
            throw new SecretCipherException("密文不能为空");
        }
        int separator = ciphertext.indexOf(VERSION_SEPARATOR);
        if (separator <= 0 || separator == ciphertext.length() - 1) {
            throw new SecretCipherException("密文格式非法：缺少版本前缀");
        }
        String keyVersion = ciphertext.substring(0, separator);
        requireKeyVersion(keyVersion);

        byte[] combined;
        try {
            combined = Base64.getDecoder().decode(ciphertext.substring(separator + 1));
        } catch (IllegalArgumentException ex) {
            throw new SecretCipherException("密文格式非法：Base64 解码失败", ex);
        }
        if (combined.length <= NONCE_LENGTH + TAG_LENGTH - 1) {
            throw new SecretCipherException("密文格式非法：长度不足");
        }
        byte[] nonce = new byte[NONCE_LENGTH];
        byte[] payload = new byte[combined.length - NONCE_LENGTH];
        System.arraycopy(combined, 0, nonce, 0, NONCE_LENGTH);
        System.arraycopy(combined, NONCE_LENGTH, payload, 0, payload.length);
        return new Parsed(keyVersion, nonce, payload);
    }

    /**
     * 从密文串里取密钥版本（<strong>不解密</strong>）。
     *
     * <p>运维用它查「哪些行还用旧密钥」，不需要解密。
     *
     * @param ciphertext 密文串
     * @return 版本号
     * @throws SecretCipherException 格式非法
     */
    public static String keyVersionOf(String ciphertext) {
        return parse(ciphertext).keyVersion();
    }

    /**
     * 校验版本号的形状。
     *
     * @param keyVersion 版本号
     * @throws SecretCipherException 形状非法
     */
    private static void requireKeyVersion(String keyVersion) {
        if (keyVersion == null || keyVersion.length() < 2
                || keyVersion.charAt(0) != 'v') {
            throw new SecretCipherException("密钥版本格式非法（应形如 v1）");
        }
        for (int i = 1; i < keyVersion.length(); i++) {
            if (!Character.isDigit(keyVersion.charAt(i))) {
                throw new SecretCipherException("密钥版本格式非法（应形如 v1）");
            }
        }
    }

    /**
     * 解析结果。
     *
     * @param keyVersion 密钥版本
     * @param nonce      nonce（{@link #NONCE_LENGTH} 字节）
     * @param payload    密文 + tag
     */
    public record Parsed(String keyVersion, byte[] nonce, byte[] payload) {
    }
}
