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
 * <p><strong>{@code primaryDepartmentPath} 与 {@code primaryDepartmentId} 配套</strong>：
 * 它是主部门的<strong>物化路径快照</strong>（形如 {@code /1/5/}，与本模块部门表同一份数据，
 * 不另建一套路径机制）。调用方需要「某部门及其子树」这类判定时，
 * 用路径前缀匹配即可，不必为每个员工再回查本模块——那会退化成 N+1。
 * 主部门为空（员工未分配部门）或该部门已不可解析时，
 * {@code primaryDepartmentPath} 为 {@code null}（调用方应退化为「只按部门 id」，
 * 方向是可见性收窄而不是放大）。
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
 * @param primaryDepartmentPath 主部门的物化路径，形如 {@code /1/5/}，可为 {@code null}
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
        Long primaryDepartmentId,
        String primaryDepartmentPath) {
}
