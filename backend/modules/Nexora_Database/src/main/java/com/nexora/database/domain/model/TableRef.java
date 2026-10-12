package com.nexora.database.domain.model;

/**
 * 表 / 视图引用（{@code 04} §3.4 的 {@code tables[]} 元素）。
 *
 * @param name 名称
 * @param type 类型（{@code TABLE} / {@code VIEW}——驱动原样）
 */
public record TableRef(String name, String type) {
}
