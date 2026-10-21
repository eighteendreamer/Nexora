package com.nexora.ai.domain.model;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * 请求摘要（SHA-256 十六进制，{@code 02} §二 / `01` D2206）。
 *
 * <h2>⚠️ 为什么存摘要而不是原文</h2>
 * <p>prompt 里会有租户的业务数据。存原文 = 在 AI 模块里多一份「业务数据的副本」，
 * 而它有自己的保留期、访问权与导出面（审计能导出、日志能检索）。
 * 摘要足够回答「这两次调用是不是同一个请求」与「调用方日志里的那条对应哪次调用」。
 *
 * <p>⚠️ 正则与库层 {@code ck_ai_invocation_digest} 同源（`03` §二 闸门 ③）。
 *
 * @param value 64 位小写十六进制
 */
public record PromptDigest(String value) {

    /** 形状（与库层 CHECK 同源）。 */
    private static final Pattern PATTERN = Pattern.compile("^[0-9a-f]{64}$");

    /**
     * 构造（校验）。
     *
     * @param value 摘要
     */
    public PromptDigest {
        if (value == null || !PATTERN.matcher(value).matches()) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID, "请求摘要必须是 64 位小写十六进制");
        }
    }

    /**
     * 对一段文本求摘要。
     *
     * @param text 文本（可空 → 空串的摘要）
     * @return 摘要
     */
    public static PromptDigest of(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(
                    (text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
            return new PromptDigest(HexFormat.of().formatHex(hash));
        } catch (NoSuchAlgorithmException unavailable) {
            // ⚠️ JDK 必须提供 SHA-256；走到这里说明运行环境异常，直接炸比静默降级好
            throw new IllegalStateException("JVM 不支持 SHA-256", unavailable);
        }
    }
}
