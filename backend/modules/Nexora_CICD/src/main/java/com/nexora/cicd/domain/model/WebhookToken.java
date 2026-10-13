package com.nexora.cicd.domain.model;

import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * Webhook token（{@code 02-domain-model.md} §2.1 —— **全生命周期只出现一次**）。
 *
 * <h2>⚠️⚠️ 类型事实：库里只有哈希，明文只在这里</h2>
 * <p>与 M10 主机密钥确认的「三段式」同思想：**签发（{@code generate()}）→ 回显一次
 * （创建 / 轮换的响应）→ 比对（哈希点查）**。{@link #sha256Hex(String)} 是哈希的
 * <strong>唯一实现</strong>——签发时的落库值与 webhook 入口的比对值都来自它
 * （两处各写一份 = 必然分叉）。
 *
 * <p>库层同源：{@code ck_ci_repository_token_shape}（{@code ^[0-9a-f]{64}$}——形状 CHECK
 * 顺带防「顺手存明文」）+ {@code uk_ci_repository_token}（**全局唯一**——webhook 的 URL
 * 只有 provider+token，它必须能唯一定位一个仓库）。
 *
 * <p>⚠️ 明文形态：{@code whk_} + 32 位十六进制（{@code 04} §3.1 的响应示例逐字）。
 *
 * @param plaintext 明文 token（**只应存在于签发 / 回显的一瞬**）
 */
public record WebhookToken(String plaintext) {

    /** 明文前缀（{@code 04} §3.1 的 {@code whk_7f3a…}）。 */
    public static final String PREFIX = "whk_";

    /** 随机部分长度（16 字节 = 32 位十六进制）。 */
    private static final int RANDOM_HEX_LENGTH = 32;

    private static final SecureRandom RANDOM = new SecureRandom();

    public WebhookToken {
        if (plaintext == null || plaintext.isBlank()) {
            throw new NexoraException(CiErrorCode.CI_WEBHOOK_TOKEN_INVALID, "webhook token 不能为空");
        }
    }

    /**
     * 签发一个新 token（创建仓库 / 轮换时调用——**每次都是新值**）。
     *
     * @return 新 token（明文只应回显一次）
     */
    public static WebhookToken generate() {
        byte[] bytes = new byte[RANDOM_HEX_LENGTH / 2];
        RANDOM.nextBytes(bytes);
        return new WebhookToken(PREFIX + HexFormat.of().formatHex(bytes));
    }

    /**
     * 明文 → SHA-256 十六进制（**唯一实现**——落库与比对共用）。
     *
     * @param plaintext 明文（任意字符串：入口比对时收到的可能不是本平台签发的形状）
     * @return 64 位小写十六进制
     */
    public static String sha256Hex(String plaintext) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(plaintext.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            // SHA-256 是 JDK 必备算法——到达这里说明运行环境损坏（fail-fast）
            throw new IllegalStateException("SHA-256 不可用", error);
        }
    }

    /**
     * 本实例的哈希（落库形态）。
     *
     * @return 64 位十六进制
     */
    public String hash() {
        return sha256Hex(plaintext);
    }

    /**
     * ⚠️ redact：{@code toString()} 永远不返回明文（与 {@link SecretValue} 同一判据——
     * 它同样是凭据）。
     */
    @Override
    public String toString() {
        return PREFIX + "***";
    }
}
