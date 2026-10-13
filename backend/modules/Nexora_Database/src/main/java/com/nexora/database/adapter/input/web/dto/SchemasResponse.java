package com.nexora.database.adapter.input.web.dto;

import java.util.List;

/**
 * schema 列表响应（{@code 04} §3.4 第 2 层）。
 *
 * <p>PG 有意义；MySQL 单层（返回空列表 —— 统一层级模型的单层语义）。
 *
 * @param schemas schema 名列表
 */
public record SchemasResponse(List<SchemaNode> schemas) {

    /**
     * schema 节点。
     *
     * @param name schema 名
     */
    public record SchemaNode(String name) {
    }

    /**
     * 由名字列表装配。
     *
     * @param names schema 名列表
     * @return 响应
     */
    public static SchemasResponse from(List<String> names) {
        return new SchemasResponse(names.stream().map(SchemaNode::new).toList());
    }
}
