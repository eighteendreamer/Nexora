package com.nexora.project.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 项目恢复归档事件。
 *
 * <p>预期订阅方：M07 / M08 / M09（把项目内容从只读改回可写）。
 *
 * <p>与 {@link ProjectArchivedEvent} 成对：归档可逆（决策 D24），
 * 因此「恢复」也必须通知订阅方，否则 M07 / M08 的内容会永久停留在只读状态。
 *
 * @param tenantId   租户标识
 * @param projectId  项目标识
 * @param occurredAt 事件发生时间
 */
public record ProjectUnarchivedEvent(long tenantId, long projectId, Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 发生时间为空
     */
    public ProjectUnarchivedEvent {
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
