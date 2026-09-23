package com.nexora.task.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 任务层级移动事件。
 *
 * <p><strong>一次移动只发一个事件</strong>，{@code affectedCount} 承载
 * 「被一并移动的后代数」（{@code 06-event-contract.md} §5.1）——
 * 若为每个后代发一个事件，一次移动会产生 N 个事件，而订阅方（M19 通知）
 * 只会对「任务被移走了」这个事实感兴趣，不会关心每一个后代。
 *
 * <p>两个 {@code parentId} 都可空：{@code previousParentId} 为 {@code null}
 * 表示「之前是根任务」；{@code newParentId} 为 {@code null} 表示「提升为根」。
 *
 * @param tenantId         租户标识
 * @param taskId           任务标识
 * @param projectId        所属项目标识
 * @param previousParentId 旧父任务 id，{@code null} = 之前是根
 * @param newParentId      新父任务 id，{@code null} = 提升为根
 * @param affectedCount    被一并移动的后代节点数（不含自身）
 * @param occurredAt       事件发生时间
 */
public record TaskMovedEvent(
        long tenantId,
        long taskId,
        long projectId,
        Long previousParentId,
        Long newParentId,
        int affectedCount,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws IllegalArgumentException 后代数为负
     * @throws NullPointerException     发生时间为空
     */
    public TaskMovedEvent {
        if (affectedCount < 0) {
            throw new IllegalArgumentException("被移动的后代数不能为负：" + affectedCount);
        }
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
