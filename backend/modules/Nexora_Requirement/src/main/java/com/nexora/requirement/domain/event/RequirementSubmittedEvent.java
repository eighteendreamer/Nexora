package com.nexora.requirement.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 需求提交事件（{@code DRAFT → SUBMITTED} 与 {@code REJECTED → SUBMITTED}）。
 *
 * <p>预期订阅方：M19（通知评审人）。<strong>当前无订阅方</strong>。
 *
 * <p><strong>两个来源共用本事件</strong>：{@code resubmit} 的语义是「重新进入评审队列」，
 * 与首次提交对订阅方的含义相同（「这条需求可以评审了」）。
 * 若拆成两个事件，订阅方必须同时订阅两个才能不漏——那是订阅方容易犯的错。
 * 需要区分「第几次提交」的订阅方可以回查变更记录。
 *
 * <p>{@code projectId} 是 {@code long} 而不是 {@code Long}：提交时<strong>必定</strong>有项目
 * （没有项目的需求提交后除创建者外没人看得见，评审无法进行，
 * 因此状态机会以 {@code REQUIREMENT_PROJECT_REQUIRED} 拒绝）。
 * 这一点与 {@link RequirementCreatedEvent} 的 {@code Long projectId} 不同——
 * 用类型把这个不变量表达出来，订阅方就不需要判空。
 *
 * @param tenantId      租户标识
 * @param requirementId 需求标识
 * @param projectId     所属项目标识（提交时必非空）
 * @param submittedAt   提交时间
 * @param operatorId    操作人的账号标识
 */
public record RequirementSubmittedEvent(
        long tenantId,
        long requirementId,
        long projectId,
        Instant submittedAt,
        String operatorId) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 提交时间 / 操作人为空
     */
    public RequirementSubmittedEvent {
        Objects.requireNonNull(submittedAt, "提交时间不能为空");
        Objects.requireNonNull(operatorId, "操作人不能为空");
    }
}
