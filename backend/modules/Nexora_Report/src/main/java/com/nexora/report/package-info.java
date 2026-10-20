/**
 * Nexora 报表模块（M18）：数据集 / 图表 / 看板。
 *
 * <h2>⚠️ 三条边界（{@code 00-scope.md}）</h2>
 * <ol>
 *   <li><b>数据源不归本模块</b> —— 连接与凭据在 M17；本模块只经
 *       {@code DatabaseQueryFacade} 取数（{@code §61} 三层权限的第三层在 M17）；</li>
 *   <li><b>不解析 SQL</b> —— 只读闸门（多语句 / DML / DDL）在 M17 的执行链里；</li>
 *   <li><b>不做低代码 Builder</b> —— §28 原文禁止；看板是 12 列固定网格。</li>
 * </ol>
 *
 * <h2>⚠️ 没有 {@code api} 包 / 没有 {@code events} 包</h2>
 * <p>v1 零跨模块消费者（{@code MEMORY.md} 2.18）；0 事件（{@code 06} 逐条核过）。
 */
@org.springframework.modulith.ApplicationModule
package com.nexora.report;
