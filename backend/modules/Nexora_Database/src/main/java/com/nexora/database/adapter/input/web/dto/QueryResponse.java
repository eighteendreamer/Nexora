package com.nexora.database.adapter.input.web.dto;

import com.nexora.database.application.QueryExecutionService;
import com.nexora.database.domain.model.ColumnMeta;
import java.util.List;

/**
 * 执行查询的响应（{@code 04} §3.6 —— 成功与截断是**同一个 200**）。
 *
 * <p>⚠️ {@code status ∈ {SUCCEEDED, TRUNCATED}}（**截断不是错误** —— {@code 00} D6；
 * {@code rowCount} 是<strong>返回的</strong>行数）。{@code rows} 是 string 化的二维数组
 * （二进制 → 占位、精度不丢、null 保 null —— {@code 02} §6.3）。失败路径整体走异常
 * （400/404/409/502/504 —— 失败时前端通过历史列表找回本次记录）。
 *
 * @param status        状态（SUCCEEDED / TRUNCATED）
 * @param columns       列元数据
 * @param rows          行（string 化）
 * @param rowCount      返回的行数
 * @param elapsedMillis 耗时毫秒
 * @param historyId     本次执行的历史行 id（「这次执行 ⇒ 历史行」跳转）
 */
public record QueryResponse(
        String status,
        List<ColumnNode> columns,
        List<List<String>> rows,
        int rowCount,
        long elapsedMillis,
        long historyId) {

    /**
     * 列节点。
     *
     * @param name     列名
     * @param typeName 类型名
     * @param kind     档位
     */
    public record ColumnNode(String name, String typeName, String kind) {
    }

    /**
     * 由执行结果装配。
     *
     * @param result 执行结果
     * @return 响应
     */
    public static QueryResponse from(QueryExecutionService.QueryResult result) {
        return new QueryResponse(
                result.outcome().truncated() ? "TRUNCATED" : "SUCCEEDED",
                result.outcome().columns().stream().map(QueryResponse::toNode).toList(),
                result.outcome().rows(),
                result.outcome().rowCount(),
                result.outcome().elapsedMillis(),
                result.historyId());
    }

    /**
     * 列元数据 → 节点。
     *
     * @param meta 列元数据
     * @return 节点
     */
    private static ColumnNode toNode(ColumnMeta meta) {
        return new ColumnNode(meta.name(), meta.typeName(), meta.kind().name());
    }
}
