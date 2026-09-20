package com.nexora.project.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 项目创建成功事件。
 *
 * <p>预期订阅方：M07 / M08 / M09（初始化项目上下文）。
 *
 * <p>{@code organizationId} 是刻意携带的（决策 D103）：订阅方需要判断
 * 「这个事件是否与我有关」，而它自己的数据也按企业维度组织。
 *
 * @param tenantId       租户标识
 * @param projectId      项目标识
 * @param organizationId 归属企业标识
 * @param code           项目编码（供订阅方展示与建本地索引）
 * @param leadEmployeeId 负责人员工标识，可为 {@code null}
 * @param occurredAt     事件发生时间
 */
public record ProjectCreatedEvent(
        long tenantId,
        long projectId,
        long organizationId,
        String code,
        Long leadEmployeeId,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 必要字段为空
     */
    public ProjectCreatedEvent {
        Objects.requireNonNull(code, "项目编码不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
