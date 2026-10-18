package com.nexora.core.common.text;

import java.nio.charset.StandardCharsets;

/**
 * UTF-8 文本工具（<strong>纯静态函数</strong> —— 无 Spring 依赖，可直测）。
 *
 * <h2>⚠️⚠️ 为什么它在 Core（而不是某个模块里）</h2>
 * <p>「按 <strong>UTF-8 字节</strong>上限截断、且<strong>不切断字符</strong>」这一形状，
 * M14（CI 的单段日志上限）与 M15（部署的阶段输出上限）<strong>完全同形</strong>。
 * 按 {@code AGENTS.md}「同一规则只能有一个可信实现」，第二份出现之前就上提
 * （{@code ROADMAP} <strong>TD-17</strong>；与 TD-12 / TD-13 / TD-15 / TD-16 同一手法）。
 *
 * <h2>⚠️⚠️ 上提时抓到并修掉的一个<strong>真缺陷</strong>（2026-10-18）</h2>
 * <p>M14 的旧实现按 <strong>char</strong> 逐个累加、并注释「代理对按 6 字节保守估算，
 * 宁可少留一个字符」—— 但那条估算<strong>挡不住半个字符</strong>：
 * <pre>
 *   "😀😀"（两个代理对，共 4 个 char），上限 5：
 *   第 1 个 char（高代理）→ 3 字节，累计 3；
 *   第 2 个 char（低代理）→ 3+3=6 &gt; 5 → **在此 break** → substring(0,1)
 *   = 只有一个<strong>高代理</strong> = 非法 UTF-8（编码成 '?'，1 字节）
 * </pre>
 * 而 M14 的旧断言只查「字节数 ≤ 上限」—— 半个代理对正好是 1 字节，于是<strong>假绿</strong>
 * （{@code MEMORY.md} 5.1：断言「不超限」证明不了「合法」）。
 * <p><strong>修法</strong>：按 <strong>code point</strong> 迭代（{@code codePointAt} +
 * {@code Character.charCount}），并用<strong>精确</strong>的 UTF-8 字节数（1/2/3/4）——
 * 既不会切半个字符，也不再无谓地少留一个字符。
 *
 * <h2>⚠️ 为什么不能用 {@code substring(0, n)}</h2>
 * <p>上限的口径是<strong>字节</strong>（库层 `octet_length`、配置的 KB 都是字节），
 * 而 {@code String.length()} 是 <strong>char</strong>。中文一个字 3 字节：
 * 按 char 截断会<strong>超限</strong>。
 */
public final class Utf8Text {

    private Utf8Text() {
    }

    /**
     * 按 UTF-8 字节上限截断（**按 code point 切** —— 永不产出半个字符）。
     *
     * @param text     文本（可空 → 返回空串）
     * @param maxBytes 上限（字节；≤0 视为不限制）
     * @return 截断后的文本（未超限时<strong>原样返回同一个实例</strong>）
     */
    public static String truncate(String text, int maxBytes) {
        if (text == null) {
            return "";
        }
        if (maxBytes <= 0 || text.getBytes(StandardCharsets.UTF_8).length <= maxBytes) {
            return text;
        }
        int bytes = 0;
        int index = 0;
        while (index < text.length()) {
            int codePoint = text.codePointAt(index);
            int byteCount = utf8Length(codePoint);
            if (bytes + byteCount > maxBytes) {
                break;
            }
            bytes += byteCount;
            // ⚠️ 跳过整个 code point（代理对是 2 个 char）—— 这是「不切半个字符」的唯一落点
            index += Character.charCount(codePoint);
        }
        return text.substring(0, index);
    }

    /**
     * 一个 code point 的 UTF-8 字节数（<strong>精确</strong>，不是保守估算）。
     *
     * @param codePoint Unicode 码点
     * @return 1 / 2 / 3 / 4
     */
    private static int utf8Length(int codePoint) {
        if (codePoint < 0x80) {
            return 1;
        }
        if (codePoint < 0x800) {
            return 2;
        }
        return codePoint < 0x10000 ? 3 : 4;
    }
}
