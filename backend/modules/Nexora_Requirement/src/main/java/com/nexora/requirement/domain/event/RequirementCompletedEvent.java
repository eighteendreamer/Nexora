package com.nexora.requirement.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 需求完成事件（{@code IN_PROGRESS → DONE}）。
 *
 * <p>预期订阅方：M08（把关联任务一并收口）、M09（回归测试完成）、M19。
 * <strong>当前无订阅方</strong>。
 *
 * <p>{@code projectId} 是 {@code long}：能走到 {@code DONE} 的需求必定
 * 先经过 {@code APPROVED}，而批准要求有项目（提交时即要求，流转表第 1 行）。
 *
 * <p>完成有一个<strong>跨聚合前置条件</strong>：全部子需求必须是 {@code DONE} 或
 * {@code CANCELLED}（流转表第 9 行）。该校验在命令服务里由
 * {@code RequirementHierarchyPolicy.requireChildrenDone} 执行，<strong>不</strong>在聚合内
 * ——聚合看不到子需求。因此本事件到达订阅方时，「子需求都已收口」这个事实成立；
 * 订阅方不必自己再查一遍。
 *
 * <p><strong>本契约的已知缺口：{@code reopen} 没有对应事件</strong>
 * （{@code DONE → IN_PROGRESS}，流转表第 10 行）。{@code 06-event-contract.md} §3.1
 * 的 12 个事件里没有 {@code RequirementReopenedEvent}。
 * 后果是：订阅方无法通过事件感知「已完成的需求被重开」，只能轮询或回查详情。
 * 这是<strong>刻意的记录</strong>而不是遗漏——本模块的订阅方当前为 0，
 * 补事件应等到真正有订阅方提出需求时（新增事件是向后兼容的，
 * 而事件一旦发布就不能改语义）。
 *
 * @param tenantId      租户标识
 * @param requirementId 需求标识
 * @param projectId     所属项目标识
 * @param completedAt   完成时间
 * @param operatorId    操作人的账号标识
 */
public record RequirementCompletedEvent(
        long tenantId,
        long requirementId,
        long projectId,
        Instant completedAt,
        String operatorId) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 完成时间 / 操作人为空
     */
    public RequirementCompletedEvent {
        Objects.requireNonNull(completedAt, "完成时间不能为空");
        Objects.requireNonNull(operatorId, "操作人不能为空");
    }
}
