package com.nexora.database.domain.model;

/**
 * 元数据浏览的列定义（{@code 04} §3.4 的 {@code columns[]} 元素——比结果列多一个可空性）。
 *
 * @param name     列名
 * @param typeName 类型名（原样）
 * @param kind     档位
 * @param nullable 是否可空（{@code DatabaseMetaData} 的 NULLABLE 列）
 */
public record ColumnDefinition(String name, String typeName, ColumnKind kind, boolean nullable) {
}
