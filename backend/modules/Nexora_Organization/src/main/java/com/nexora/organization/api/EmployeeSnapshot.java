package com.nexora.organization.api;

import java.time.LocalDate;

/**
 * 员工只读快照。
 *
 * <p>只含标识与必要标量，不含领域实体（{@code 04-api-contract.md} §8）。
 * 刻意不返回部门 / 团队关系集合：调用方若需要结构数据，
 * 应显式调用 {@link OrganizationQueryFacade} 的对应方法，
 * 让「查了多少数据」在调用点可见。
 *
 * @param id                  员工标识
 * @param tenantId            所属租户标识
 * @param organizationId      所属企业标识
 * @param userId              关联账号标识，可为 {@code null}
 * @param employeeNo          工号
 * @param name                姓名
 * @param email               邮箱，可为 {@code null}
 * @param phone               手机号，可为 {@code null}
 * @param positionId          岗位标识，可为 {@code null}
 * @param status              员工状态
 * @param active              当前是否在职（状态为 ACTIVE）
 * @param hiredAt             入职日期，可为 {@code null}
 * @param resignedAt          离职日期，可为 {@code null}
 * @param primaryDepartmentId 主部门标识，可为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record EmployeeSnapshot(
        long id,
        long tenantId,
        long organizationId,
        String userId,
        String employeeNo,
        String name,
        String email,
        String phone,
        Long positionId,
        String status,
        boolean active,
        LocalDate hiredAt,
        LocalDate resignedAt,
        Long primaryDepartmentId) {
}
