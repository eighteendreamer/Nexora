package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.UpdateTaskWorkLogCommand;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 修改工时请求（{@code PATCH} 语义）。
 *
 * <p>对应 {@code 04-api-contract.md} §9。
 *
 * <p><strong>四个字段都要求显式提供</strong>（而不是「不传就不改」）：
 * 工时的字段少且相互关联（日期 + 时长 + 备注），把它做成「部分更新」会让
 * 「我只想改时长」与「备注被清空」同时成立。这里用 {@code @NotNull} 要求
 * 调用方提交完整的目标值——工时记录是短的、低频的，整体提交没有成本。
 *
 * <p>{@code workDate} 不晚于今天、{@code hours} 的区间 {@code (0, 24]} 由应用层校验
 * （违反返回 {@code TASK_WORK_LOG_DATE_IN_FUTURE} / {@code TASK_WORK_LOG_HOURS_INVALID}）。
 *
 * @param workDate 工作日期，必填
 * @param hours    工时（{@code (0, 24]}），必填
 * @param note     备注（≤ 500），可为 {@code null}
 * @param version  乐观锁版本，必填
 */
public record UpdateTaskWorkLogRequest(
        @NotNull(message = "修改工时必须指定工作日期")
        LocalDate workDate,
        @NotNull(message = "修改工时必须填写工时")
        BigDecimal hours,
        @Size(max = 500, message = "工时备注不能超过 500 个字符")
        String note,
        @NotNull(message = "修改工时必须提供 version（乐观锁）")
        Long version) {

    /**
     * 转成应用层命令。
     *
     * @return 修改工时命令
     */
    public UpdateTaskWorkLogCommand toCommand() {
        return new UpdateTaskWorkLogCommand(workDate, hours, note, version);
    }
}
