package com.nexora.task.domain.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/**
 * 工时登记事件。
 *
 * <p>预期订阅方：M13（报表）。<strong>当前无订阅方</strong>
 * （{@code 06-event-contract.md} §3.3）。
 *
 * <p><strong>带 {@code hours} 与 {@code workDate} 而不是只带「登记了一条工时」</strong>：
 * 报表的输入就是「谁、哪天、几小时」，若事件只给一个 id，
 * 订阅方就必须回查——而回查会拿到<strong>最新</strong>的值，
 * 于是「先登记 8 小时、后改成 4 小时」会变成「收到了 8 小时的通知 + 查到了 4 小时」，
 * 两次记录互相矛盾。这里带的是<strong>登记那一刻的快照值</strong>，与
 * {@code TaskAssignedEvent} 带 {@code previousAssigneeEmployeeId} 同一理由。
 *
 * <p><strong>{@code hours} 用 {@code BigDecimal}</strong>：库层是
 * {@code numeric(5,2)}，用 {@code double} 会在「0.1 + 0.2」这类值上产生
 * 二进制浮点误差，而工时要被 {@code SUM} 汇总——误差会累积。
 * 事件载荷允许 {@code BigDecimal}（它仍是值类型，{@code 06-event-contract.md} §3.4 禁令 4）。
 *
 * <p><strong>不含 {@code note}</strong>：备注是自由文本，属于禁令 1 的「不携带长文本」；
 * 且它可能含具体工作内容（客户名等），不适合进事件与日志。
 *
 * @param tenantId   租户标识（异步线程里 {@code TenantContext} 可能为空，订阅方用它）
 * @param taskId     任务标识
 * @param projectId  所属项目标识
 * @param employeeId 员工标识（<strong>谁</strong>登记的工时）
 * @param workDate   工作日期（<strong>哪天</strong>）
 * @param hours      工时（<strong>几小时</strong>，{@code (0, 24]}）
 * @param occurredAt 事件发生时间
 */
public record TaskWorkLogRecordedEvent(
        long tenantId,
        long taskId,
        long projectId,
        long employeeId,
        LocalDate workDate,
        BigDecimal hours,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 工作日期 / 工时 / 发生时间为空
     */
    public TaskWorkLogRecordedEvent {
        Objects.requireNonNull(workDate, "工作日期不能为空");
        Objects.requireNonNull(hours, "工时不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
