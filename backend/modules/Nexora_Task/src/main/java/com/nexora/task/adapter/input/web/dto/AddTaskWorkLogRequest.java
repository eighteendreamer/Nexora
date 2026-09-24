package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.AddTaskWorkLogCommand;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 登记工时请求。
 *
 * <p>对应 {@code 04-api-contract.md} §9.1。
 *
 * <p><strong>{@code employeeId} 允许不是当前用户</strong>（契约 §9.1）：组长可以代记
 * 下属工时。权限点是 {@code task:worklog}（不是「只能记自己的」）——这是刻意的，
 * 代记是真实需求，而「只能记自己的」会让每个组长都要有一个下属的账号。
 * 员工必须是本租户在职员工，否则 {@code TASK_ASSIGNEE_NOT_FOUND}。
 *
 * <p><strong>{@code workDate} 不晚于今天</strong>：这条只能由应用层校验
 * （库层做不到，{@code 03-database-design.md} §5.3），违反返回
 * {@code TASK_WORK_LOG_DATE_IN_FUTURE}。{@code hours} 的区间
 * {@code (0, 24]} 同理，违反返回 {@code TASK_WORK_LOG_HOURS_INVALID}。
 *
 * @param employeeId 员工标识，必填
 * @param workDate   工作日期，必填
 * @param hours      工时（{@code (0, 24]}），必填
 * @param note       备注（≤ 500），可为 {@code null}
 */
public record AddTaskWorkLogRequest(
        @NotNull(message = "工时记录必须指定员工")
        Long employeeId,
        @NotNull(message = "工时记录必须指定工作日期")
        LocalDate workDate,
        @NotNull(message = "工时记录必须填写工时")
        BigDecimal hours,
        @Size(max = 500, message = "工时备注不能超过 500 个字符")
        String note) {

    /**
     * 转成应用层命令。
     *
     * @return 登记工时命令
     */
    public AddTaskWorkLogCommand toCommand() {
        return new AddTaskWorkLogCommand(employeeId, workDate, hours, note);
    }
}
