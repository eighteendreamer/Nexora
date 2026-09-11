package com.nexora.tenant.domain.model;

/**
 * 配置值类型。
 *
 * <p>对应 {@code 02-domain-model.md} §4.1。值统一以文本存储，
 * 由本类型决定解析方式；解析失败即拒绝写入。
 */
public enum SettingValueType {

    /** 字符串。 */
    STRING,

    /** 数字（整数或小数）。 */
    NUMBER,

    /** 布尔值：true / false。 */
    BOOLEAN,

    /** JSON 结构。 */
    JSON
}
