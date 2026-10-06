package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.query.TestCaseChangeLogView;
import java.time.Instant;

/**
 * 用例变更记录响应（{@code GET /api/v1/test-cases/{id}/change-logs}）。
 *
 * <p>对应 {@code 04-api-contract.md} §9.4。
 *
 * <p>⚠️ <strong>{@code oldValue} / {@code newValue} 是已脱敏的可读摘要</strong>：
 * 正文、步骤内容、附件 {@code storageKey}、版本 {@code snapshot}
 * <strong>一律不进这里</strong>（{@code 02-domain-model.md} §7.3 的脱敏纪律）。
 *
 * @param changeType    变更分类
 * @param fieldName     字段名；{@code changeType} 不是 {@code UPDATED} 时为 {@code null}
 * @param oldValue      旧值（已脱敏），可为 {@code null}
 * @param newValue      新值（已脱敏），可为 {@code null}
 * @param createdAt     发生时间
 * @param createdByName 操作人姓名，可为 {@code null}
 */
public record TestCaseChangeLogResponse(
        String changeType,
        String fieldName,
        String oldValue,
        String newValue,
        Instant createdAt,
        String createdByName) {

    /**
     * 由读模型构造。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TestCaseChangeLogResponse from(TestCaseChangeLogView view) {
        return new TestCaseChangeLogResponse(
                view.changeType(),
                view.fieldName(),
                view.oldValue(),
                view.newValue(),
                view.createdAt(),
                view.createdByName());
    }
}
