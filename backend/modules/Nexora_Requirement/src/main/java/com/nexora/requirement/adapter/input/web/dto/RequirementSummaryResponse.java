package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.query.RequirementSummaryView;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 需求列表项响应。
 *
 * <p>对应 {@code 04-api-contract.md} §3.2 的 {@code RequirementSummary}。
 * <strong>刻意比详情少</strong>（没有 {@code description}、没有自定义字段），
 * 理由见读模型 {@code RequirementSummaryView} 的类注释。
 *
 * <p>时间与日期以字符串输出（ISO-8601）：契约 §1.2 明确「时间格式 ISO-8601 字符串」，
 * 而 {@code ProjectSnapshot} 已确立该做法。{@code null} 原样输出（前端按可空处理）。
 *
 * @param id              需求标识
 * @param code            需求编码
 * @param title           标题
 * @param status          状态
 * @param requirementType 类型
 * @param priority        优先级编码，可为 {@code null}
 * @param projectId       所属项目标识，可为 {@code null}
 * @param projectName     项目名，解析不到时为 {@code null}
 * @param ownerEmployeeId 负责人员工标识，可为 {@code null}
 * @param ownerName       负责人姓名，解析不到时为 {@code null}
 * @param dueDate         截止日期，可为 {@code null}
 * @param childCount      直接子需求数
 * @param commentCount    未删除的评论数
 * @param updatedAt       更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record RequirementSummaryResponse(
        Long id,
        String code,
        String title,
        String status,
        String requirementType,
        String priority,
        Long projectId,
        String projectName,
        Long ownerEmployeeId,
        String ownerName,
        LocalDate dueDate,
        long childCount,
        long commentCount,
        Instant updatedAt) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static RequirementSummaryResponse from(RequirementSummaryView view) {
        return new RequirementSummaryResponse(
                view.id(),
                view.code(),
                view.title(),
                view.status(),
                view.requirementType(),
                view.priority(),
                view.projectId(),
                view.projectName(),
                view.ownerEmployeeId(),
                view.ownerName(),
                view.dueDate(),
                view.childCount(),
                view.commentCount(),
                view.updatedAt());
    }
}
