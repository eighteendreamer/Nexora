package com.nexora.database.api;

import java.util.List;

/**
 * 只读查询结果快照（{@code 01-module-design.md} D112 —— api 的跨模块形状）。
 *
 * <h2>⚠️ 为什么是「快照」而不是复用领域模型</h2>
 * <p>调用方（如 M18 报表）<strong>不得</strong>依赖本模块的 {@code domain} ——
 * 直接暴露领域类型会让调用方跟着领域的每次改动一起漂移。快照<strong>自包含</strong>：
 * 它只引用 JDK 类型，读到的每一个字段都是调用方在“取数那一刻”看到的事实。
 *
 * <h2>⚠️ 三条与 Web 信封同源的约定（{@code 02} §6.2/6.3）</h2>
 * <ul>
 *   <li>{@code rows} 是 <strong>string 化</strong>的二维数组 —— 二进制列是占位
 *       （{@code [binary N bytes]}）、精度不丢（不转 double）、null 保 null；</li>
 *   <li>{@code truncated} 是<strong>结果状态</strong>不是错误（{@code 00} D6）——
 *       被行数帽/字节帽截断时，拿到的是「前 N 行 + 这个标志」；</li>
 *   <li>{@code historyId} 指回本模块的查询历史行（「这次取数 ⇒ 历史」可追溯）。</li>
 * </ul>
 *
 * @param columns       列元数据（按 SELECT 顺序）
 * @param rows          行（string 化二维数组；行内按列顺序）
 * @param rowCount      返回的行数（**不是**匹配总行数 —— SQL 本来也不给）
 * @param truncated     是否被限额截断（**不是错误**）
 * @param elapsedMillis 耗时毫秒
 * @param historyId     本次执行的历史行 id（成功 / 被拒 / 超时 / 失败都有历史；
 *                      本快照只在成功路径出现）
 */
public record QueryResultSnapshot(
        List<Column> columns,
        List<List<String>> rows,
        int rowCount,
        boolean truncated,
        long elapsedMillis,
        long historyId) {

    /**
     * 列元数据（快照内的嵌套形状 —— 不引用领域的 {@code ColumnMeta}）。
     *
     * @param name     列名
     * @param typeName 目标库原文的类型名
     * @param kind     档位名（{@code NUMBER} / {@code TEXT} / {@code DATETIME} /
     *                 {@code BOOLEAN} / {@code BINARY} / {@code OTHER}）——
     *                 ⚠️ 用字符串而不是引枚举：形状相同 ≠ 概念相同（{@code MEMORY.md} 1.8②），
     *                 跨模块契约不共享领域的类型名字
     */
    public record Column(String name, String typeName, String kind) {
    }
}
