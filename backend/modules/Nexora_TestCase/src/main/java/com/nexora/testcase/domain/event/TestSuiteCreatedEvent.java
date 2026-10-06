package com.nexora.testcase.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 测试套件创建成功事件。
 *
 * <p>预期订阅方：M19（通知）、M13（报表）。<strong>当前无订阅方</strong>
 * （{@code 06-event-contract.md} §3.3）。
 *
 * <p><strong>为什么带 {@code parentId} 而不带 {@code path}</strong>：
 * {@code path} 是<strong>物化路径的内部表示</strong>（含自身 id 的字符串），
 * 它<strong>会在子树移动时整体变化</strong>——把它写进事件等于让订阅方
 * 依赖一个易变的实现细节。{@code parentId} 是稳定的结构信息。
 *
 * <p><strong>不带 {@code depth}</strong>：它是可从树推导的派生值，
 * 且订阅方要树结构时会自己查。
 *
 * @param tenantId      租户标识
 * @param testSuiteId   套件标识
 * @param testProjectId 所属测试项目
 * @param parentId      父套件标识；{@code null} 表示根套件
 * @param name          套件名称
 * @param occurredAt    事件发生时间
 */
public record TestSuiteCreatedEvent(
        long tenantId,
        long testSuiteId,
        long testProjectId,
        Long parentId,
        String name,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 名称或发生时间为空
     */
    public TestSuiteCreatedEvent {
        Objects.requireNonNull(name, "套件名称不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
