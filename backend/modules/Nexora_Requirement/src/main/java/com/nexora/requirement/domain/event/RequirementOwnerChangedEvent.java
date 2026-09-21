package com.nexora.requirement.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 需求负责人变更事件。
 *
 * <p>预期订阅方：M19（通知新旧负责人）。<strong>当前无订阅方</strong>。
 *
 * <p><strong>为什么它独立于 {@link RequirementUpdatedEvent}</strong>：
 * 那个事件刻意<strong>只记字段名、不记值</strong>（避免把内容搬进事件），
 * 而负责人变更的通知必须知道「从谁变成谁」。
 * 两个标识是短标量、决策价值高，因此单独一个事件携带新旧值——
 * 这是「载荷要包含订阅方做决策所需的最小信息」的又一个实例。
 *
 * <p><strong>取消负责人的表达是 {@code null}</strong>，不是「一个特殊的 0」：
 * {@code newOwnerEmployeeId == null} 表示「负责人被清空」。
 * 订阅方必须区分 {@code null}（无负责人）与 {@code 0}（不存在的员工）——
 * 后者永远不会出现，因为员工标识都是正数主键。
 *
 * <p><strong>两个值不会同时为 {@code null} 且相等</strong>：无变化时不应发布本事件。
 * 这一点在构造器里显式校验——「发了事件但什么都没变」会让订阅方做一次无意义的
 * 通知或索引更新，而这类噪声不会有人报障。
 *
 * <p><strong>本事件不代表「负责人是有效的员工」</strong>：员工的在职状态由 M02 维护，
 * M07 不存跨模块快照（决策 D33），因此不校验、也不订阅离职事件
 * （决策 D95：离职不改变「当时是谁负责的」这个历史事实）。
 * 需要「当前负责人是否在职」的订阅方自己调 M02 的
 * {@code com.nexora.organization.api}。
 *
 * @param tenantId           租户标识
 * @param requirementId      需求标识
 * @param oldOwnerEmployeeId 原负责人员工标识，可为 {@code null}（原先无负责人）
 * @param newOwnerEmployeeId 新负责人员工标识，可为 {@code null}（清空负责人）
 * @param operatorId         操作人的账号标识
 * @param occurredAt         事件发生时间
 */
public record RequirementOwnerChangedEvent(
        long tenantId,
        long requirementId,
        Long oldOwnerEmployeeId,
        Long newOwnerEmployeeId,
        String operatorId,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 操作人 / 发生时间为空
     * @throws IllegalArgumentException 新旧负责人相同
     */
    public RequirementOwnerChangedEvent {
        Objects.requireNonNull(operatorId, "操作人不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
        if (Objects.equals(oldOwnerEmployeeId, newOwnerEmployeeId)) {
            throw new IllegalArgumentException(
                    "新旧负责人相同（" + oldOwnerEmployeeId + "），无变化时不应发布本事件");
        }
    }
}
