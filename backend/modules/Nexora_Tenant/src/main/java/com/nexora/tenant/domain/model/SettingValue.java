package com.nexora.tenant.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.tenant.domain.TenantErrorCode;
import java.math.BigDecimal;

/**
 * 配置值对象。
 *
 * <p>统一以文本存储，由 {@link SettingValueType} 决定解析方式。
 * 构造时即按声明类型试解析，解析失败直接拒绝——避免把非法值写进库里，
 * 等到读取方解析时才暴露问题。
 *
 * @param raw  原始文本值
 * @param type 值类型
 */
public record SettingValue(String raw, SettingValueType type) {

    public SettingValue {
        if (type == null) {
            throw new NexoraException(TenantErrorCode.SETTING_VALUE_TYPE_MISMATCH, "配置值类型不能为空");
        }
        if (raw == null) {
            throw new NexoraException(TenantErrorCode.SETTING_VALUE_TYPE_MISMATCH, "配置值不能为空");
        }
        validate(raw, type);
    }

    /**
     * 构造字符串配置值。
     *
     * @param raw 文本值
     * @return 配置值
     */
    public static SettingValue ofString(String raw) {
        return new SettingValue(raw, SettingValueType.STRING);
    }

    /**
     * 构造数字配置值。
     *
     * @param raw 数字文本
     * @return 配置值
     */
    public static SettingValue ofNumber(String raw) {
        return new SettingValue(raw, SettingValueType.NUMBER);
    }

    /**
     * 构造布尔配置值。
     *
     * @param raw 布尔文本
     * @return 配置值
     */
    public static SettingValue ofBoolean(String raw) {
        return new SettingValue(raw, SettingValueType.BOOLEAN);
    }

    /**
     * 按声明类型解析为布尔值。
     *
     * @return 布尔值
     */
    public boolean asBoolean() {
        return Boolean.parseBoolean(raw.trim());
    }

    /**
     * 按声明类型解析为数字。
     *
     * @return 数字
     */
    public BigDecimal asNumber() {
        return new BigDecimal(raw.trim());
    }

    /**
     * 判断原始文本是否与给定文本等价（忽略首尾空白）。
     *
     * @param other 待比较文本
     * @return 是否等价
     */
    public boolean sameAs(String other) {
        return other != null && raw.trim().equals(other.trim());
    }

    private static void validate(String raw, SettingValueType type) {
        String trimmed = raw.trim();
        switch (type) {
            case NUMBER -> {
                try {
                    new BigDecimal(trimmed);
                } catch (NumberFormatException ex) {
                    throw new NexoraException(
                            TenantErrorCode.SETTING_VALUE_TYPE_MISMATCH,
                            "配置值声明为 NUMBER 但无法解析为数字：" + raw);
                }
            }
            case BOOLEAN -> {
                if (!"true".equalsIgnoreCase(trimmed) && !"false".equalsIgnoreCase(trimmed)) {
                    throw new NexoraException(
                            TenantErrorCode.SETTING_VALUE_TYPE_MISMATCH,
                            "配置值声明为 BOOLEAN 但取值不是 true/false：" + raw);
                }
            }
            case STRING, JSON -> {
                // 字符串与 JSON 无需额外解析校验
            }
            default -> throw new NexoraException(
                    TenantErrorCode.SETTING_VALUE_TYPE_MISMATCH, "不支持的配置值类型：" + type);
        }
    }
}
