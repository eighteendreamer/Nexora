package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.query.RequirementChangeLogView;
import java.time.Instant;

/**
 * 变更记录响应。
 *
 * <p>对应 {@code 04-api-contract.md} §9。
 *
 * <p><strong>{@code fieldName} 返回字段名而不是中文名</strong>：中文名由前端映射
 * （前端已经有字段标签表）。后端返回中文会让「字段名 ↔ 展示名」的映射有两处实现，
 * 而它们在字段改名后必然分叉。
 *
 * <p><strong>{@code oldValue} / {@code newValue} 可能是 {@code null}</strong>：
 * ① 新增（{@code oldValue = null}）；② {@code description} 的变更（两者都是
 * {@code null}，只表示「变了」——正文可能很长，把它写进变更记录会让这张表膨胀，
 * 且正文可能含敏感信息）。
 *
 * <p><strong>{@code asRole}</strong>：{@code OWNER} / {@code MEMBER} / {@code VIEWER} /
 * {@code GOVERNOR} / {@code SYSTEM}——它回答「这次变更是在什么身份下做的」，
 * 对治理者操作与普通成员操作的区分至关重要。
 *
 * @param id                 变更记录标识
 * @param changeType         变更分类（{@code FIELD} / {@code STATUS} / {@code HIERARCHY} / {@code LINK}）
 * @param fieldName          字段名，非 {@code FIELD} 类变更时为 {@code null}
 * @param oldValue           变更前的值，可为 {@code null}
 * @param newValue           变更后的值，可为 {@code null}
 * @param operatorId         操作人账号标识
 * @param operatorEmployeeId 操作人员工标识，可为 {@code null}
 * @param operatorName       操作人姓名，解析不到时为 {@code null}
 * @param asRole             操作身份名
 * @param changedAt          变更时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record RequirementChangeLogResponse(
        Long id,
        String changeType,
        String fieldName,
        String oldValue,
        String newValue,
        String operatorId,
        Long operatorEmployeeId,
        String operatorName,
        String asRole,
        Instant changedAt) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static RequirementChangeLogResponse from(RequirementChangeLogView view) {
        return new RequirementChangeLogResponse(
                view.id(),
                view.changeType(),
                view.fieldName(),
                view.oldValue(),
                view.newValue(),
                view.operatorId(),
                view.operatorEmployeeId(),
                view.operatorName(),
                view.asRole(),
                view.changedAt());
    }
}
