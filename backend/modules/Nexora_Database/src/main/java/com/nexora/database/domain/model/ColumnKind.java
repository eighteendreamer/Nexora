package com.nexora.database.domain.model;

import java.sql.Types;

/**
 * 结果列的类型档位（{@code 02} §6.4 —— v1 粗粒度，前端对齐/样式用）。
 *
 * <p>⚠️ 刻意**不做完整类型系统**：跨数据库家族的类型名千差万别（{@code int8} / {@code BIGINT} /
 * {@code numeric(20,0)}），平台只回答「这一列大概是什么形状」——精确的类型名由
 * {@code typeName} 原样展示（{@code 02} §九-4）。
 *
 * <p>映射按 JDBC {@link Types} 常量（两库驱动都归一到它——这是 JDBC 标准里最稳的一层）。
 */
public enum ColumnKind {

    /** 数值（右对齐）。 */
    NUMBER,

    /** 文本。 */
    TEXT,

    /** 日期 / 时间 / 时间戳。 */
    DATETIME,

    /** 布尔。 */
    BOOLEAN,

    /** 二进制（**展示为占位** `[binary N bytes]`——{@code 02} §6.3）。 */
    BINARY,

    /** 其余（含数组 / JSON / 几何等——原样展示类型名即可）。 */
    OTHER;

    /**
     * 按 JDBC 类型映射。
     *
     * @param jdbcType {@link Types} 常量
     * @return 档位（未知类型归 {@link #OTHER}）
     */
    public static ColumnKind ofJdbcType(int jdbcType) {
        return switch (jdbcType) {
            case Types.TINYINT,
                    Types.SMALLINT,
                    Types.INTEGER,
                    Types.BIGINT,
                    Types.FLOAT,
                    Types.REAL,
                    Types.DOUBLE,
                    Types.NUMERIC,
                    Types.DECIMAL -> NUMBER;
            case Types.CHAR,
                    Types.VARCHAR,
                    Types.LONGVARCHAR,
                    Types.NCHAR,
                    Types.NVARCHAR,
                    Types.LONGNVARCHAR,
                    Types.CLOB,
                    Types.NCLOB -> TEXT;
            case Types.DATE,
                    Types.TIME,
                    Types.TIMESTAMP,
                    Types.TIME_WITH_TIMEZONE,
                    Types.TIMESTAMP_WITH_TIMEZONE -> DATETIME;
            case Types.BOOLEAN, Types.BIT -> BOOLEAN;
            case Types.BINARY,
                    Types.VARBINARY,
                    Types.LONGVARBINARY,
                    Types.BLOB -> BINARY;
            default -> OTHER;
        };
    }
}
