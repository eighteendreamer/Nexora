package com.nexora.system.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;

/**
 * 自定义字段类型（实施文档 §14 列的 12 种）。
 *
 * <p><strong>只校验格式，不校验业务语义</strong>：{@code USER} / {@code DEPARTMENT}
 * 类型的值是否是本租户的有效对象，需要跨模块查询，会让本模块依赖 M01–M03，
 * 模块边界彻底破裂。取值语义由使用方业务模块负责。
 */
public enum FieldType {

    /** 短文本。 */
    STRING,
    /** 长文本。 */
    TEXT,
    /** 整数。 */
    NUMBER,
    /** 小数。 */
    DECIMAL,
    /** 布尔。 */
    BOOLEAN,
    /** 日期。 */
    DATE,
    /** 日期时间。 */
    DATETIME,
    /** 单选。 */
    SELECT,
    /** 多选。 */
    MULTI_SELECT,
    /** 用户（仅校验是数值主键，不查用户是否存在）。 */
    USER,
    /** 部门（同上）。 */
    DEPARTMENT,
    /** 项目（同上）。 */
    PROJECT,
    /** 服务器（同上）。 */
    SERVER;

    /** 数据库存储与 API 传输使用的小写名。 */
    public String externalName() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * 按小写名解析。
     *
     * @param name 小写名
     * @return 字段类型
     * @throws NexoraException 名称不合法时
     */
    public static FieldType fromExternal(String name) {
        if (name == null) {
            throw new NexoraException(SystemErrorCode.CUSTOM_FIELD_VALUE_INVALID, "字段类型不能为空");
        }
        for (FieldType type : values()) {
            if (type.externalName().equalsIgnoreCase(name.trim())) {
                return type;
            }
        }
        throw new NexoraException(
                SystemErrorCode.CUSTOM_FIELD_VALUE_INVALID, "不支持的字段类型：" + name);
    }

    /**
     * 校验取值能否被本类型解析（空值一律放行，必填由使用方业务模块判断）。
     *
     * @param value 取值
     * @throws NexoraException 无法解析时
     */
    public void assertParsable(String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        String trimmed = value.trim();
        switch (this) {
            case NUMBER -> parseInteger(trimmed);
            case DECIMAL -> parseDecimal(trimmed);
            case BOOLEAN -> {
                if (!"true".equalsIgnoreCase(trimmed) && !"false".equalsIgnoreCase(trimmed)) {
                    fail("值不是合法布尔（只接受 true / false）：" + trimmed);
                }
            }
            case DATE -> parseDate(trimmed);
            case DATETIME -> parseDateTime(trimmed);
            case USER, DEPARTMENT, PROJECT, SERVER -> parseInteger(trimmed);
            default -> {
                // STRING / TEXT / SELECT / MULTI_SELECT：任何字符串都是合法取值
            }
        }
    }

    private void parseInteger(String value) {
        try {
            Long.parseLong(value);
        } catch (NumberFormatException ex) {
            fail("值不是合法整数：" + value);
        }
    }

    private void parseDecimal(String value) {
        try {
            new BigDecimal(value);
        } catch (NumberFormatException ex) {
            fail("值不是合法数字：" + value);
        }
    }

    private void parseDate(String value) {
        try {
            LocalDate.parse(value);
        } catch (DateTimeParseException ex) {
            fail("值不是合法日期（期望 yyyy-MM-dd）：" + value);
        }
    }

    private void parseDateTime(String value) {
        try {
            LocalDateTime.parse(value);
        } catch (DateTimeParseException ex) {
            fail("值不是合法日期时间（期望 ISO-8601）：" + value);
        }
    }

    private static void fail(String message) {
        throw new NexoraException(SystemErrorCode.CUSTOM_FIELD_VALUE_INVALID, message);
    }
}
