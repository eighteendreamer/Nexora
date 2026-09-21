package com.nexora.requirement.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 需求被取消事件（六态 → {@code CANCELLED}，含级联）。
 *
 * <p>预期订阅方：M08（把关联任务一并置为取消）、M19。<strong>当前无订阅方</strong>。
 *
 * <p><strong>{@code projectId} 可空，且这一点必须由订阅方处理</strong>：
 * 流转表第 11 行允许 <strong>{@code DRAFT}</strong> 取消，而 {@code DRAFT} 允许没有项目
 * （决策 D18）。若这里写成 {@code long}，订阅方就会写出「取消了一定有项目」的假设，
 * 而在「草稿未选项目就被取消」这条真实路径上拿到 0 或抛异常。
 * （{@code 06-event-contract.md} §3.2 的代码草图写的是 {@code long}，
 * 那是示意；本实现的取值域来自流转表第 11 行。）
 *
 * <p><strong>{@code cascadeCount} 是本事件最需要解释的字段</strong>：
 * 取消支持 {@code cascadeCancel}，为 {@code true} 时同事务内把未终态的后代
 * 一并置为 {@code CANCELLED}（逐条写变更记录与审计）。
 * 订阅方若缓存了需求树，需要据此判断「要刷新多少条」——
 * 与 {@link RequirementMovedEvent} 的 {@code affectedDescendants} 是同一个设计意图
 * （让批量副作用可见），因此这里必须带上，不能只发一个「取消了」。
 *
 * <p><strong>命名说明</strong>：{@code 02-domain-model.md} §11.1 把这个数字叫
 * {@code cascadeCount}，而 {@code 04-api-contract.md} §4.7 的 HTTP 响应字段叫
 * {@code cascadedCount}——同一个数字的两种命名。本实现以事件契约（§11.1）为准，
 * 两者的统一待评审确认。
 *
 * <p>载荷里<strong>没有 {@code cancelReason}</strong>：理由全文可能含对个人的评价
 * （{@code 06-event-contract.md} §3.4 禁令 3）。订阅方需要时回查详情接口，
 * 而回查会走可见性校验。
 *
 * @param tenantId      租户标识
 * @param requirementId 需求标识
 * @param projectId     所属项目标识，可为 {@code null}（草稿取消时可能没有项目）
 * @param cancelledAt   取消时间
 * @param cascadeCount  被一并取消的后代数量（未级联时为 {@code 0}）
 * @param operatorId    操作人的账号标识
 */
public record RequirementCancelledEvent(
        long tenantId,
        long requirementId,
        Long projectId,
        Instant cancelledAt,
        int cascadeCount,
        String operatorId) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 取消时间 / 操作人为空
     * @throws IllegalArgumentException 级联计数为负数
     */
    public RequirementCancelledEvent {
        Objects.requireNonNull(cancelledAt, "取消时间不能为空");
        Objects.requireNonNull(operatorId, "操作人不能为空");
        if (cascadeCount < 0) {
            throw new IllegalArgumentException("级联计数不能为负数：" + cascadeCount);
        }
    }
}
