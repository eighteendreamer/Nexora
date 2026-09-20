package com.nexora.project.domain.event;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 项目基本信息变更事件。
 *
 * <p>预期订阅方：M07 / M08（缓存失效）。
 *
 * <p><strong>{@code changedFields} 是字段名集合而不是「变更前后的值」</strong>（决策 D93）：
 * 带上值会把项目描述这类长文本写进事件，而事件会进日志——
 * 既让日志膨胀，也扩大了内部信息的外泄面。订阅方拿到字段名后按需回查即可。
 *
 * @param tenantId      租户标识
 * @param projectId     项目标识
 * @param changedFields 发生变化的字段名（如 {@code ["name","description"]}）
 * @param occurredAt    事件发生时间
 */
public record ProjectUpdatedEvent(
        long tenantId,
        long projectId,
        List<String> changedFields,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 必要字段为空
     */
    public ProjectUpdatedEvent {
        changedFields = changedFields == null ? List.of() : List.copyOf(changedFields);
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
