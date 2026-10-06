package com.nexora.testcase.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 测试项目创建成功事件。
 *
 * <p>预期订阅方：M19（通知）、M13（报表）。
 * <strong>当前无订阅方</strong>（{@code 06-event-contract.md} §3.3）——
 * 没有任何上游文档把 M13 / M19 写成 M09 事件的订阅方，
 * 因此本事件的价值是「<strong>契约已定，订阅方一到就能接</strong>」。
 *
 * <p><strong>载荷只含值类型</strong>（{@code 06-event-contract.md} §3.4 禁令 3）：
 * 订阅方不需要理解 M09 的领域模型，也不会因为 M09 改了枚举取值而编译失败。
 *
 * @param tenantId      租户标识
 * @param testProjectId 测试项目标识
 * @param projectId     所属 M06 项目
 * @param name          测试项目名称（**元数据，不是正文**，可携带）
 * @param occurredAt    事件发生时间
 */
public record TestProjectCreatedEvent(
        long tenantId,
        long testProjectId,
        long projectId,
        String name,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 名称或发生时间为空
     */
    public TestProjectCreatedEvent {
        Objects.requireNonNull(name, "测试项目名称不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
