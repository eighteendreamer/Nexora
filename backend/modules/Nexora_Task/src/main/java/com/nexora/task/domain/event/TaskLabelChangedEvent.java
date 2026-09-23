package com.nexora.task.domain.event;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 任务标签变更事件（<strong>带差集</strong>，与 {@link TaskRequirementLinkedEvent} 同形）。
 *
 * <p><strong>为什么带差集而不是全量</strong>：订阅方（M13 报表 / M19 通知）
 * 需要的是「新挂了哪些标签、摘掉了哪些」，全量列表让它自己 diff——
 * 而它 diff 不了（事件是异步的，拿到时数据已经是新的了）。
 *
 * <p><strong>内容不变时不发</strong>（两个差集都为空 → 命令服务不发事件，
 * {@code 06-event-contract.md} §5.1）。
 *
 * <p><strong>只带 id 不带标签名</strong>：标签的<strong>定义</strong>在 M06
 * （{@code project.project_label}，项目内私有），M08 只存 {@code label_id}
 * （{@code 02-domain-model.md} §9.3）。事件里带标签名会让 M08 变成
 * 「标签数据的二手来源」，而那个来源会漂移；且标签被 M06 删除后，
 * 事件里的名字会与「读时容错」的结果（{@code { id, deleted: true }}）不一致。
 *
 * @param tenantId        租户标识（异步线程里 {@code TenantContext} 可能为空，订阅方用它）
 * @param taskId          任务标识
 * @param projectId       所属项目标识
 * @param addedLabelIds   新挂上的标签 id
 * @param removedLabelIds 被摘掉的标签 id
 * @param occurredAt      事件发生时间
 */
public record TaskLabelChangedEvent(
        long tenantId,
        long taskId,
        long projectId,
        List<Long> addedLabelIds,
        List<Long> removedLabelIds,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 发生时间为空
     */
    public TaskLabelChangedEvent {
        addedLabelIds = addedLabelIds == null ? List.of() : List.copyOf(addedLabelIds);
        removedLabelIds = removedLabelIds == null ? List.of() : List.copyOf(removedLabelIds);
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
