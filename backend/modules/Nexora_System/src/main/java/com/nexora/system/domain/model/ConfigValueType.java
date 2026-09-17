package com.nexora.system.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;

/**
 * 配置值类型。
 *
 * <p>值统一以字符串存储、按类型解析（决策 D13）：配置表若按类型分列，
 * 每加一种类型就要改表结构；而配置的类型集合是会变的。
 */
public enum ConfigValueType {

    /** 字符串。 */
    STRING,

    /** 整数或小数。 */
    NUMBER,

    /** 布尔。 */
    BOOLEAN,

    /** JSON（对象或数组）。 */
    JSON;

    /**
     * 校验字符串能否被本类型解析。
     *
     * <p><strong>写入时校验而不是读取时</strong>：读时校验意味着错误在运行期才暴露，
     * 而那时改配置的人已经走了；写时校验能立刻告诉管理员「这个值不对」。
     *
     * @param rawValue 原始值
     * @throws NexoraException 无法解析时
     */
    public void assertParsable(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            return;
        }
        String trimmed = rawValue.trim();
        switch (this) {
            case STRING -> {
                // 任何字符串都是合法字符串值
            }
            case NUMBER -> {
                try {
                    new java.math.BigDecimal(trimmed);
                } catch (NumberFormatException ex) {
                    throw new NexoraException(
                            SystemErrorCode.CONFIG_VALUE_INVALID,
                            "值不是合法数字：" + trimmed);
                }
            }
            case BOOLEAN -> {
                if (!"true".equalsIgnoreCase(trimmed) && !"false".equalsIgnoreCase(trimmed)) {
                    throw new NexoraException(
                            SystemErrorCode.CONFIG_VALUE_INVALID,
                            "值不是合法布尔（只接受 true / false）：" + trimmed);
                }
            }
            case JSON -> {
                String head = trimmed.substring(0, 1);
                String tail = trimmed.substring(trimmed.length() - 1);
                boolean looksLikeObject =
                        "{".equals(head) && "}".equals(tail);
                boolean looksLikeArray = "[".equals(head) && "]".equals(tail);
                if (!looksLikeObject && !looksLikeArray) {
                    throw new NexoraException(
                            SystemErrorCode.CONFIG_VALUE_INVALID,
                            "值不是合法 JSON（应以 {} 或 [] 包裹）：" + trimmed);
                }
            }
            default -> throw new NexoraException(
                    SystemErrorCode.CONFIG_VALUE_INVALID, "不支持的配置值类型：" + this);
        }
    }

    /**
     * 按类型解析取值。
     *
     * @param rawValue 原始值
     * @return 解析结果（NUMBER 返回 {@link java.math.BigDecimal}）
     */
    public Object parse(String rawValue) {
        assertParsable(rawValue);
        if (rawValue == null || rawValue.isBlank()) {
            return null;
        }
        String trimmed = rawValue.trim();
        return switch (this) {
            case NUMBER -> new java.math.BigDecimal(trimmed);
            case BOOLEAN -> Boolean.valueOf(trimmed);
            default -> trimmed;
        };
    }
}
