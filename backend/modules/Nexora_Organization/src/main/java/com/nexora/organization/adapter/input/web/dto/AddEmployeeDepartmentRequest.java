package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/**
 * 新增员工-部门归属请求。
 *
 * @param departmentId 部门标识
 * @param isPrimary    是否同时设为主部门。刻意用装箱类型 + {@code @NotNull}：
 *                     漏传时应当报校验错误，而不是被缺省成 {@code false}
 *                     而静默不设主部门（M01 教训）
 * @param joinedAt     加入该部门的日期，可为空
 */
public record AddEmployeeDepartmentRequest(
        @NotNull(message = "部门标识不能为空") Long departmentId,
        @NotNull(message = "必须显式声明是否设为主部门") Boolean isPrimary,
        LocalDate joinedAt) {
}
