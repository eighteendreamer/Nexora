package com.nexora.task.domain.event;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 任务 ↔ 需求关联变更事件（<strong>带差集</strong>）。
 *
 * <p><strong>为什么带差集而不是全量</strong>：订阅方（M13 报表 / M19 通知）
 * 需要的是「新关联了哪条需求、摘掉了哪条」，全量列表让它自己 diff——
 * 而它 diff 不了（事件是异步的，拿到时数据已经是新的了，与
 * {@code TaskAssignedEvent} 带 {@code previousAssigneeEmployeeId} 同一理由）。
 *
 * <p><strong>内容不变时不发</strong>（两个差集都为空 → 命令服务不发事件，
 * {@code 06-event-contract.md} §5.1）。
 *
 * <p><strong>只带 id 不带需求编码 / 标题</strong>：需求数据在 M07，
 * 事件里带它的字段会让 M08 变成「需求数据的二手来源」，而那个来源会漂移。
 *
 * @param tenantId             租户标识
 * @param taskId               任务标识
 * @param projectId            所属项目标识
 * @param addedRequirementIds  新关联的需求 id
 * @param removedRequirementIds 被摘掉的需求 id
 * @param occurredAt           事件发生时间
 */
public record TaskRequirementLinkedEvent(
        long tenantId,
        long taskId,
        long projectId,
        List<Long> addedRequirementIds,
        List<Long> removedRequirementIds,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 发生时间为空
     */
    public TaskRequirementLinkedEvent {
        addedRequirementIds = addedRequirementIds == null ? List.of() : List.copyOf(addedRequirementIds);
        removedRequirementIds =
                removedRequirementIds == null ? List.of() : List.copyOf(removedRequirementIds);
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
