package com.nexora.project.api;

import java.time.Instant;

/**
 * 项目成员只读快照（跨模块契约）。
 *
 * <p>对应 {@code 04-api-contract.md} §10 的 {@code membersOf}。
 *
 * <p><strong>只含 {@code ACTIVE} 成员</strong>：{@code INACTIVE}（离职 / 被移除）
 * 的成员不参与任何权限判定（领域不变式 4），把它们暴露给 M07 / M08 只会让调用方
 * 自己再判一次状态，而漏判的那一处表现为「离职的人还能被指派工作」。
 *
 * <p><strong>不含部门名</strong>：部门名是 M02 的数据，需要的一方自己调 M02。
 * 这里只给 {@code departmentId}——它是 M06 自己的部门快照列，用于数据范围判定，
 * 不是展示字段。
 *
 * @param id           成员记录标识
 * @param employeeId   员工标识
 * @param userId       关联账号标识，可为 {@code null}（员工尚未建账号）
 * @param role         项目角色（{@code OWNER} / {@code MEMBER} / {@code VIEWER}）
 * @param departmentId 部门快照标识，可为 {@code null}
 * @param joinedAt     加入时间（ISO-8601）
 */
public record ProjectMemberSnapshot(
        long id,
        long employeeId,
        String userId,
        String role,
        Long departmentId,
        String joinedAt) {

    /**
     * 把可空时间转成 ISO-8601 字符串。
     *
     * @param instant 时间，可为 {@code null}
     * @return ISO-8601 字符串，入参为 {@code null} 时返回 {@code null}
     */
    public static String iso(Instant instant) {
        return instant == null ? null : instant.toString();
    }
}
