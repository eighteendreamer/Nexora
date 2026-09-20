package com.nexora.project.application.query;

import java.time.Instant;

/**
 * 项目成员读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §2.3 的 {@code members} 数组。
 *
 * <p><strong>{@code employeeName} 来自 M02</strong>（成员表只存 {@code employeeId}）：
 * 组织模块不可用时为 {@code null}，前端应显示 {@code #<employeeId>} 而不是空白。
 *
 * <p><strong>{@code departmentId} 是快照值而不是实时值</strong>：成员表的部门列
 * 是「当前归属」的快照，由 M02 的部门变更事件刷新。因此它可能与员工当前的主部门
 * 有一段时间差——这是刻意的（数据范围问的是「现在本部门有哪些项目」，
 * 而刷新是事件驱动的最终一致）。
 *
 * @param id             成员记录标识
 * @param employeeId     员工标识
 * @param employeeName   员工姓名，解析不到时为 {@code null}
 * @param userId         关联账号标识，可为 {@code null}
 * @param role           项目角色
 * @param departmentId   部门快照标识，可为 {@code null}
 * @param departmentName 部门名称，解析不到时为 {@code null}
 * @param status         成员状态（{@code ACTIVE} / {@code INACTIVE}）
 * @param joinedAt       加入时间
 * @param leftAt         离开时间，{@code ACTIVE} 时为 {@code null}
 * @param leftReason     离开原因，{@code ACTIVE} 时为 {@code null}
 */
public record ProjectMemberView(
        Long id,
        long employeeId,
        String employeeName,
        String userId,
        String role,
        Long departmentId,
        String departmentName,
        String status,
        Instant joinedAt,
        Instant leftAt,
        String leftReason) {
}
