package com.nexora.testcase.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 用例状态流转事件（<strong>本模块最可能被 M13 订阅的事件</strong>）。
 *
 * <p>预期订阅方：M13（「有多少用例处于生效状态」）、M19（通知）。
 * <strong>当前无订阅方</strong>（{@code 06-event-contract.md} §3.3）。
 *
 * <p><strong>为什么它是<u>唯一</u>的状态事件</strong>
 * （与 M08 的关键差异，{@code 06-event-contract.md} §3.2.1）：
 * <table border="1">
 *   <caption>与 M08 的对比</caption>
 *   <tr><th>模块</th><th>事件设计</th></tr>
 *   <tr><td>M08 任务</td>
 *       <td>在 {@code TaskStatusChangedEvent} 之外<strong>另发</strong>
 *           {@code TaskCompletedEvent} / {@code TaskCancelledEvent} 等，
 *           因为订阅方要的粒度不同（M19 要「状态变了」，M13 要「完成了」）</td></tr>
 *   <tr><td><strong>M09 用例</strong></td>
 *       <td>只有 4 个状态、<strong>没有终态之外的语义分支</strong>，
 *           因此<strong>发一个就够</strong>：订阅方从 {@code toStatus} 就能判断它关心什么。
 *           多发明细事件会让「一次流转产生几个事件」变成订阅方要依赖的常识，
 *           而 M08 §6.1 已明确「订阅方不得依赖同一操作内多个事件的顺序」——
 *           <strong>M09 干脆不产生这个复杂度</strong></td></tr>
 * </table>
 *
 * <p>⚠️ <strong>{@code fromStatus} / {@code toStatus} 用 {@code String} 不用枚举</strong>
 * （{@code 06-event-contract.md} §3.4 禁令 3）：
 * 订阅方不会因为 M09 加了一个状态取值而<strong>编译失败</strong>，
 * 但<strong>必须处理未知值</strong>（{@code 02-domain-model.md} §12.4）。
 *
 * <p><strong>每次流转都发</strong>（与「内容不变不发事件」不冲突）：
 * 状态流转<strong>本身就是变化</strong>。库层的状态机已保证
 * 「同状态流转」会被 {@code TEST_CASE_STATUS_NO_CHANGE} 拒绝，
 * 因此不存在「发了事件但其实没变」的情况。
 *
 * @param tenantId   租户标识
 * @param testCaseId 用例标识
 * @param projectId  所属 M06 项目
 * @param fromStatus 流转前状态（{@code DRAFT} / {@code ACTIVE} / {@code DEPRECATED} / {@code ARCHIVED}）
 * @param toStatus   流转后状态
 * @param occurredAt 事件发生时间
 */
public record TestCaseStatusChangedEvent(
        long tenantId,
        long testCaseId,
        long projectId,
        String fromStatus,
        String toStatus,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException     任一状态或发生时间为空
     * @throws IllegalArgumentException 前后状态相同（流转应产生变化）
     */
    public TestCaseStatusChangedEvent {
        Objects.requireNonNull(fromStatus, "流转前状态不能为空");
        Objects.requireNonNull(toStatus, "流转后状态不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
        if (fromStatus.equals(toStatus)) {
            throw new IllegalArgumentException(
                    "状态流转事件的前后状态不能相同：" + fromStatus);
        }
    }
}
