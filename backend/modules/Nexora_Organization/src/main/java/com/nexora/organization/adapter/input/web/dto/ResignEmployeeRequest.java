package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/**
 * 办理离职请求（高危）。
 *
 * <p>离职日期与原因<strong>均必填</strong>（设计决策 D26）：离职是有历史意义的事件，
 * 不记录原因与时间会让后续的离职率统计与合规追溯无从下手。
 *
 * @param resignedAt 离职日期
 * @param reason     离职原因
 * @param confirmed  是否已二次确认，必须显式传 {@code true}
 */
public record ResignEmployeeRequest(
        @NotNull(message = "离职日期不能为空") LocalDate resignedAt,
        @NotBlank(message = "离职原因不能为空") String reason,
        @NotNull(message = "必须显式声明是否已二次确认") Boolean confirmed) {
}
