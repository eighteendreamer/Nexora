package com.nexora.cicd.domain.service;

import java.nio.charset.StandardCharsets;
import java.util.Collection;

/**
 * 日志净化（**纯函数**——{@code 01} D105 的承重墙：脱敏与截断）。
 *
 * <h2>⚠️⚠️ 脱敏在<u>写侧</u>（先脱敏后落库）</h2>
 * <p>{@link #redact} 用**本 run 注入的全部秘密值**逐一对输出做替换（原值 → {@code ***}）——
 * 调用点在「组装段并落库之前」；仓储不负责（唯一可查的证据：直查库的集成用例）。
 *
 * <p>⚠️ **只做原值替换，不做编码变体**（base64 等——E4 的定型）：
 * 变体漏报的后果如实登记（脚本自己把秘密 base64 后打印 = 平台脱敏不住——
 * 与「脚本自己打印的敏感值不受控」同一条残余风险）。
 *
 * <h2>⚠️ 截断是 UTF-8 <u>字节</u>口径（与库层/配置的尺一致）</h2>
 * <p>{@link #truncateUtf8} 单遍扫描、**不切断代理对**（保守：代理对按 6 字节估算——
 * 宁可少留一个字符，不可产出半个字符的非法 UTF-8）。
 */
public final class LogSanitizer {

    /** 脱敏占位符（与平台既有形态一致）。 */
    public static final String MASK = "***";

    private LogSanitizer() {
    }

    /**
     * 把输出里的秘密原值替换为 {@code ***}。
     *
     * @param output       原始输出（stdout+stderr 合并）
     * @param secretValues 本 run 注入的秘密**原值**（空集合 = 原样返回）
     * @return 已脱敏的文本
     */
    public static String redact(String output, Collection<String> secretValues) {
        if (output == null || output.isEmpty() || secretValues == null || secretValues.isEmpty()) {
            return output == null ? "" : output;
        }
        String redacted = output;
        for (String secret : secretValues) {
            if (secret != null && !secret.isEmpty()) {
                redacted = redacted.replace(secret, MASK);
            }
        }
        return redacted;
    }

    /**
     * 按 UTF-8 字节上限截断。
     *
     * @param text     文本（可空）
     * @param maxBytes 上限（字节；≤0 视为不限制）
     * @return 截断后的文本（未超限时原样返回）
     */
    public static String truncateUtf8(String text, int maxBytes) {
        if (text == null) {
            return "";
        }
        if (maxBytes <= 0 || text.getBytes(StandardCharsets.UTF_8).length <= maxBytes) {
            return text;
        }
        int bytes = 0;
        int index = 0;
        for (; index < text.length(); index++) {
            char ch = text.charAt(index);
            // 保守估算：BMP 按 1/2/3 字节，代理对按 6 字节（宁可早停——不产出非法序列）
            int charBytes = ch < 0x80 ? 1 : ch < 0x800 ? 2 : 3;
            if (bytes + charBytes > maxBytes) {
                break;
            }
            bytes += charBytes;
        }
        return text.substring(0, index);
    }
}
