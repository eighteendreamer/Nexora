package com.nexora.project.adapter.input.web.dto;

import com.nexora.project.application.query.ProjectMemberView;
import java.time.Instant;

/**
 * 项目成员响应。
 *
 * <p>对应 {@code 04-api-contract.md} §2.3 与 §3.1。
 *
 * <p><strong>{@code employeeName} / {@code departmentName} 可能为 {@code null}</strong>：
 * 组织模块不可用时按读降级处理（{@code null} + WARN 日志），
 * 而不是让成员列表打不开。
 *
 * <p><strong>{@code userId} 与 {@code employeeId} 同时给出</strong>：前者是账号（可空，
 * 员工尚未建账号时为空），后者是成员身份锚点。把账号暴露出去是因为前端需要它做
 * 「这是我的视图吗」的判断；它不是敏感信息，但也不应被当作权限依据。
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
 * @param leftAt         离开时间，仍在项目内时为 {@code null}
 * @param leftReason     离开原因（{@code REMOVED} / {@code LEFT}），仍在项目内时为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record ProjectMemberResponse(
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

    /**
     * 由读模型构造响应。
     *
     * @param view 成员读模型
     * @return 响应
     */
    public static ProjectMemberResponse from(ProjectMemberView view) {
        return new ProjectMemberResponse(
                view.id(),
                view.employeeId(),
                view.employeeName(),
                view.userId(),
                view.role(),
                view.departmentId(),
                view.departmentName(),
                view.status(),
                view.joinedAt(),
                view.leftAt(),
                view.leftReason());
    }
}
