package com.nexora.database.domain.model;

import java.util.List;

/**
 * 查询执行结果（{@code 02} §6.2——{@code api} 的跨模块快照与 Web 信封同形）。
 *
 * @param columns       列元数据
 * @param rows          行（**string 化的二维数组**——{@code 02} §6.3 的三条规则：
 *                      二进制→占位、精度不丢（不转 double）、null 保 null）
 * @param rowCount      返回的行数（**不是**匹配总行数——SQL 本来也不给）
 * @param truncated     是否被行数帽 / 字节帽截断（**不是错误**——{@code 00} D6）
 * @param elapsedMillis 耗时毫秒
 */
public record QueryOutcome(
        List<ColumnMeta> columns,
        List<List<String>> rows,
        int rowCount,
        boolean truncated,
        long elapsedMillis) {
}
