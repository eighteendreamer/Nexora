package com.nexora.project.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 里程碑完成事件。
 *
 * <p>预期订阅方：M08（展示层刷新）、M20（通知）。
 *
 * <p>只在<strong>完成</strong>时发，不在重开时发：重开是「纠正误操作」，
 * 而完成是「一个目标节点达成了」——后者才值得通知。若将来 M08 需要感知重开，
 * 应新增一个事件而不是给本事件加 {@code action} 字段（那会让订阅方必须处理
 * 两种语义，而它们的处理逻辑不同）。
 *
 * @param tenantId    租户标识
 * @param projectId   项目标识
 * @param milestoneId 里程碑标识
 * @param occurredAt  事件发生时间
 */
public record ProjectMilestoneCompletedEvent(
        long tenantId,
        long projectId,
        long milestoneId,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 发生时间为空
     */
    public ProjectMilestoneCompletedEvent {
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
