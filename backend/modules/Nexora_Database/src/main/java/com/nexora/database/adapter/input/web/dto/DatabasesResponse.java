package com.nexora.database.adapter.input.web.dto;

import java.util.List;

/**
 * 库 / 目录列表响应（{@code 04} §3.4 第 1 层）。
 *
 * <p>PG：仅回连接默认库一项（scope = 连接的默认库）；MySQL：目录列表。
 *
 * @param databases 库名列表
 */
public record DatabasesResponse(List<DatabaseNode> databases) {

    /**
     * 库节点。
     *
     * @param name 库名
     */
    public record DatabaseNode(String name) {
    }

    /**
     * 由名字列表装配。
     *
     * @param names 库名列表
     * @return 响应
     */
    public static DatabasesResponse from(List<String> names) {
        return new DatabasesResponse(names.stream().map(DatabaseNode::new).toList());
    }
}
