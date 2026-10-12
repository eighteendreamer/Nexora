package com.nexora.database.domain.model;

/**
 * 查询结果的列元数据（{@code 04} §3.6 的 {@code columns[]} 元素）。
 *
 * @param name     列名（驱动原样给出）
 * @param typeName 类型名（**原样**——{@code int8} / {@code VARCHAR} 不做翻译，{@code 02} §九-4）
 * @param kind     档位（前端对齐与占位样式的依据）
 */
public record ColumnMeta(String name, String typeName, ColumnKind kind) {
}
