package com.nexora.database.adapter.input.web.dto;

import com.nexora.database.domain.model.ColumnDefinition;
import java.util.List;

/**
 * 列列表响应（{@code 04} §3.4 第 4 层）。
 *
 * @param columns 列节点列表
 */
public record ColumnsResponse(List<ColumnNode> columns) {

    /**
     * 列节点。
     *
     * @param name     列名
     * @param typeName 类型名（目标库原文）
     * @param kind     档位（NUMBER / TEXT / DATETIME / BOOLEAN / BINARY / OTHER）
     * @param nullable 是否可空
     */
    public record ColumnNode(String name, String typeName, String kind, boolean nullable) {
    }

    /**
     * 由端口结果装配。
     *
     * @param definitions 列定义列表
     * @return 响应
     */
    public static ColumnsResponse from(List<ColumnDefinition> definitions) {
        return new ColumnsResponse(definitions.stream()
                .map(column -> new ColumnNode(
                        column.name(), column.typeName(), column.kind().name(), column.nullable()))
                .toList());
    }
}
