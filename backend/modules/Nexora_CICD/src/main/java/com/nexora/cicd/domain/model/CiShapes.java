package com.nexora.cicd.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraError;
import com.nexora.core.common.exception.NexoraException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * M14 值对象的**共用形状**（package-private —— 模块内的「形状的家」，`MEMORY.md` 1.8①）。
 *
 * <p>为什么集中在一处：{@code RepositoryName} / {@code PipelineName}（显示名族）、
 * {@code VariableKey} / {@code SecretKey}（键族）、{@code VariableValue} / {@code SecretValue}
 * （值族）**各自的规则完全相同**——分成几份实现，下一次改规则就会只改一处
 * （AGENTS.md 硬约束②：「同一规则只有一个可信实现」）。
 *
 * <h2>⚠️ 「抛哪个错误码」由调用方给（形状共用 ≠ 语义相同）</h2>
 * <p>{@code MEMORY.md} 1.8②：形状相同 ≠ 概念相同——变量的键/值错误该报
 * {@code CI_VARIABLE_INVALID}、秘密的该报 {@code CI_SECRET_INVALID}（方向不同），
 * 因此 {@code error} 是<strong>参数</strong>，不是写死在这里的常量。
 */
final class CiShapes {

    /** 键形状：{@code ^[A-Z][A-Z0-9_]{0,63}$}（与库层两条 {@code _key_shape} CHECK 同源）。 */
    private static final Pattern KEY = Pattern.compile("^[A-Z][A-Z0-9_]{0,63}$");

    /** 配置值上限（4 KB —— 与库层 {@code octet_length <= 4096} 同尺）。 */
    private static final int MAX_VALUE_BYTES = 4096;

    private CiShapes() {
    }

    /**
     * 显示名（仓库 / 流水线）：非空、trim、≤ max、无控制字符。
     *
     * @param value     原始值
     * @param field     字段名（进消息）
     * @param maxLength 上限（与库层 varchar 同宽）
     * @return trim 后的值
     */
    static String requireDisplayName(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, field + "不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    field + "不能超过 " + maxLength + " 个字符，实际：" + trimmed.length());
        }
        requireNoControlChars(trimmed, field);
        return trimmed;
    }

    /**
     * 配置键：{@code ^[A-Z][A-Z0-9_]{0,63}$}。
     *
     * @param value 原始值
     * @param field 字段名（进消息）
     * @param error 调用方的错误码（变量 / 秘密方向不同）
     * @return 值本身（键**不** trim —— 形状已排除空白，trim 会掩盖用户的错误写法）
     */
    static String requireKey(String value, String field, NexoraError error) {
        if (value == null || !KEY.matcher(value).matches()) {
            throw new NexoraException(
                    error, field + "必须以字母开头、只含大写字母 / 数字 / 下划线，且不超过 64 个字符");
        }
        return value;
    }

    /**
     * 配置值：非空、拒换行与 NUL（E1a 定型）、≤ 4 KB（UTF-8 字节）。
     *
     * @param value 原始值
     * @param field 字段名（进消息）
     * @param error 调用方的错误码
     * @return 值本身（**不 trim** —— 尾随空格可能是秘密的一部分）
     */
    static String requireConfigValue(String value, String field, NexoraError error) {
        if (value == null || value.isBlank()) {
            throw new NexoraException(error, field + "不能为空");
        }
        if (value.indexOf('\n') >= 0 || value.indexOf('\0') >= 0) {
            throw new NexoraException(error, field + "不得包含换行或 NUL 字符");
        }
        int bytes = value.getBytes(StandardCharsets.UTF_8).length;
        if (bytes > MAX_VALUE_BYTES) {
            throw new NexoraException(
                    error, field + "不能超过 " + MAX_VALUE_BYTES + " 字节，实际：" + bytes);
        }
        return value;
    }

    /** 无控制字符（{@code < 0x20} 或 {@code 0x7F}）——显示名族共用。 */
    static void requireNoControlChars(String value, String field) {
        for (int index = 0; index < value.length(); index++) {
            char ch = value.charAt(index);
            if (ch < 0x20 || ch == 0x7F) {
                throw new NexoraException(ErrorCode.BAD_REQUEST, field + "不得包含控制字符");
            }
        }
    }
}
