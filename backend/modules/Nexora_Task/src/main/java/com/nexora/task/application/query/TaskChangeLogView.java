package com.nexora.task.application.query;

import java.time.Instant;

/**
 * 变更记录读模型（对应 {@code GET /api/v1/tasks/{taskId}/change-logs}）。
 *
 * <p>对应 {@code 04-api-contract.md} §10.1。
 *
 * <p><strong>{@code oldValue} / {@code newValue} 的内容禁令</strong>
 * （{@code 02-domain-model.md} §7.3）：<strong>不含任务描述正文、评论正文、
 * 自定义字段值、{@code storageKey}</strong>。因此前端不能靠变更记录
 * 「还原历史版本」——这是刻意的（长文本与敏感值不进变更记录）。
 *
 * @param id                 变更记录标识
 * @param changeType         变更分类（{@code FIELD} / {@code STATUS} / {@code HIERARCHY} / {@code LINK}）
 * @param fieldName          字段名；状态变更时为 {@code null}
 * @param oldValue           旧值（已脱敏），可为 {@code null}
 * @param newValue           新值（已脱敏），可为 {@code null}
 * @param operatorId         操作人账号标识
 * @param operatorEmployeeId 操作人员工标识，可为 {@code null}
 * @param asRole             操作身份名（{@code OWNER} / {@code MEMBER} / …）
 * @param changedAt          变更时间
 */
public record TaskChangeLogView(
        Long id,
        String changeType,
        String fieldName,
        String oldValue,
        String newValue,
        String operatorId,
        Long operatorEmployeeId,
        String asRole,
        Instant changedAt) {
}
