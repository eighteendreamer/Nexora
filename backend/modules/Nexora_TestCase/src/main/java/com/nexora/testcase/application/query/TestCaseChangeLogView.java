package com.nexora.testcase.application.query;

import java.time.Instant;

/**
 * 用例变更记录（读模型）。
 *
 * <p>对应 {@code 04-api-contract.md} §9.4。
 *
 * <p>⚠️ <strong>{@code oldValue} / {@code newValue} 是已脱敏的可读摘要</strong>：
 * 正文（描述 / 前置条件 / 预期结果）、步骤内容、附件 {@code storageKey}、
 * 版本 {@code snapshot} <strong>一律不进这里</strong>
 * （{@code 02-domain-model.md} §7.3 的脱敏纪律）。
 * 这些字段只记「它变了」这个事实（如 {@code "3 步"} / {@code "5 步"}）。
 *
 * <p>⚠️ <strong>本接口不提供 {@code changeType} 筛选</strong>
 * （{@code 04-api-contract.md} §9.4，O-41 的教训）：第一版就不提供该参数，
 * 从而<strong>不可能出现「契约说可选、实现拒绝」的错位</strong>。
 * 列表只按时间倒序。
 *
 * @param changeType    变更分类（{@code CREATED} / {@code UPDATED} / {@code STATUS} /
 *                      {@code STEPS} / {@code LINK} / {@code TAG} / {@code VERSION}）
 * @param fieldName     字段名；{@code changeType} 不是 {@code UPDATED} 时为 {@code null}
 * @param oldValue      旧值（已脱敏），可为 {@code null}
 * @param newValue      新值（已脱敏），可为 {@code null}
 * @param createdAt     发生时间
 * @param createdByName 操作人姓名，可为 {@code null}
 */
public record TestCaseChangeLogView(
        String changeType,
        String fieldName,
        String oldValue,
        String newValue,
        Instant createdAt,
        String createdByName) {
}
