package com.nexora.cicd.domain.service;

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
     * <p>⚠️ <strong>纯委托</strong>（{@code ROADMAP} <strong>TD-17</strong>）：实现在
     * {@link com.nexora.core.common.text.Utf8Text#truncate} —— M15 的部署输出上限
     * 与这里是<strong>同一形状</strong>，转义/截断规则复制一份，第二份迟早漏掉某个形态
     * （代理对被切成半个 = 非法 UTF-8）。
     * <p>⚠️ 保留这个方法（而不是让调用方直接引用 Core）的理由：
     * 本模块的调用点读起来是「日志净化的一部分」，且<strong>行为一字不变</strong>。
     *
     * @param text     文本（可空）
     * @param maxBytes 上限（字节；≤0 视为不限制）
     * @return 截断后的文本（未超限时原样返回）
     */
    public static String truncateUtf8(String text, int maxBytes) {
        return com.nexora.core.common.text.Utf8Text.truncate(text, maxBytes);
    }
}
