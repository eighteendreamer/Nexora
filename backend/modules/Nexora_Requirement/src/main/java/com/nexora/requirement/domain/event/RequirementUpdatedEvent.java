package com.nexora.requirement.domain.event;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 需求基本信息更新事件。
 *
 * <p>预期订阅方：M19（通知关注人）、M20（搜索索引增量）。
 * <strong>当前无订阅方</strong>（{@code 06-event-contract.md} §3.3）。
 *
 * <p><strong>载荷只记「哪些字段变了」，不记「变成了什么」</strong>
 * （{@code 02-domain-model.md} §11.1）：改动后的值可能包含正文、自定义字段取值、
 * 甚至疑似凭据（后者会被 {@code RequirementCustomFieldValidator} 拒绝，
 * 但标题与描述不受它管）。需要新值的订阅方<strong>回查详情接口</strong>——
 * 而回查会走可见性校验，比事件直接携带内容更安全。
 *
 * <p>{@code changedFields} 用<strong>字段名</strong>（{@code title} / {@code description}
 * / {@code priority} / {@code ownerEmployeeId} / {@code dueDate} / {@code requirementType}
 * / {@code projectId}）而不是序号：序号是编码细节，改名后订阅方的映射会静默失效。
 * 字段名与 {@code requirement_change_log.field_name} 同源
 * （{@code 02-domain-model.md} §6.3），两处口径一致。
 *
 * <p><strong>负责人变更不走本事件</strong>：它有自己的
 * {@link RequirementOwnerChangedEvent}（因为它需要携带新旧两个值，
 * 而本事件刻意不带值）。一次更新若同时改了负责人与标题，
 * 会发<strong>两个</strong>事件——订阅方需自行处理「同一事务里的多个事件」。
 *
 * @param tenantId      租户标识
 * @param requirementId 需求标识
 * @param changedFields 发生变化的字段名列表（不可为空；无变化时不应发布本事件）
 * @param operatorId    操作人的账号标识
 * @param occurredAt    事件发生时间
 */
public record RequirementUpdatedEvent(
        long tenantId,
        long requirementId,
        List<String> changedFields,
        String operatorId,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段，并把字段名列表复制为不可变列表。
     *
     * @throws NullPointerException 字段名列表 / 操作人 / 发生时间为空
     */
    public RequirementUpdatedEvent {
        Objects.requireNonNull(changedFields, "变更字段列表不能为空");
        changedFields = List.copyOf(changedFields);
        Objects.requireNonNull(operatorId, "操作人不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
