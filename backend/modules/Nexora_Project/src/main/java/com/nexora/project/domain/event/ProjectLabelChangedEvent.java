package com.nexora.project.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 项目标签变更事件（增 / 删 / 改）。
 *
 * <p>预期订阅方：M08（标签引用校验）。M06 <strong>不检查</strong>「M08 是否还引用着
 * 被删掉的标签」——依赖方向禁止 M06 读 M08。M08 订阅本事件后自行告警。
 *
 * <p>与 M04 的 {@code MenuCatalogChangedEvent} → M03 的处理同一模式：
 * <strong>「我改了定义」由我通知，「你引用的东西没了」由你判断</strong>。
 *
 * @param tenantId   租户标识
 * @param projectId  项目标识
 * @param labelId    标签标识
 * @param action     变更动作（{@code CREATED} / {@code UPDATED} / {@code DELETED}）
 * @param occurredAt 事件发生时间
 */
public record ProjectLabelChangedEvent(
        long tenantId,
        long projectId,
        long labelId,
        String action,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 动作或发生时间为空
     */
    public ProjectLabelChangedEvent {
        Objects.requireNonNull(action, "变更动作不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
