package com.nexora.testcase.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 测试套件移动事件（<strong>含整棵子树</strong>）。
 *
 * <p>预期订阅方：M19（通知）、M13（报表）。<strong>当前无订阅方</strong>
 * （{@code 06-event-contract.md} §3.3）。
 *
 * <p><strong>为什么带 {@code affectedCount}</strong>：
 * 移动套件是<strong>一次业务操作、N 行副作用</strong>
 * （被移动节点的全部后代都改了 {@code path} 与 {@code depth}）。
 * {@code affectedCount} 让订阅方能回答「这次移动影响面多大」，
 * 而不必自己重算子树。
 *
 * <p><strong>为什么不发 N 个「单个套件被移动」的事件</strong>
 * （{@code 06-event-contract.md} §5.1 的「一次业务操作 → 一次事件发布」）：
 * 用户在界面上点了一次「移动」，就应该只产生<strong>一个</strong>事件——
 * 否则 M19 会推送 N 条通知，M13 的「结构变更次数」会虚高 N 倍。
 *
 * @param tenantId         租户标识
 * @param testSuiteId      被移动的套件标识
 * @param testProjectId    所属测试项目
 * @param previousParentId 移动前的父套件；{@code null} 表示原本是根套件
 * @param newParentId      移动后的父套件；{@code null} 表示提升为根套件
 * @param affectedCount    受影响的后代行数（不含被移动节点自己）
 * @param occurredAt       事件发生时间
 */
public record TestSuiteMovedEvent(
        long tenantId,
        long testSuiteId,
        long testProjectId,
        Long previousParentId,
        Long newParentId,
        int affectedCount,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException     发生时间为空
     * @throws IllegalArgumentException 受影响行数为负
     */
    public TestSuiteMovedEvent {
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
        if (affectedCount < 0) {
            throw new IllegalArgumentException("受影响行数不能为负：" + affectedCount);
        }
    }
}
