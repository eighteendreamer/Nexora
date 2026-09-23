package com.nexora.task.domain.event;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 任务基本信息更新事件（{@code PATCH} 后）。
 *
 * <p><strong>只在 {@code ChangeSet} 非空时发</strong>（{@code 06-event-contract.md} §5.1）：
 * 「用户点了保存但什么都没改」不应产生一条无意义的事件
 * （并触发 M19 发一条无意义的通知）。
 *
 * <p>{@code changedFields} 是<strong>字段名列表</strong>而不是新旧值：
 * 值可能含长文本（描述）或敏感内容，而「哪些字段变了」是订阅方唯一需要的信息
 * （{@code 06-event-contract.md} §3.4 禁令 1 / 2）。
 *
 * @param tenantId      租户标识
 * @param taskId        任务标识
 * @param projectId     所属项目标识
 * @param changedFields 发生变化的字段名（如 {@code title} / {@code status}）
 * @param occurredAt    事件发生时间
 */
public record TaskUpdatedEvent(
        long tenantId,
        long taskId,
        long projectId,
        List<String> changedFields,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 字段列表 / 发生时间为空
     */
    public TaskUpdatedEvent {
        changedFields = changedFields == null ? List.of() : List.copyOf(changedFields);
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
