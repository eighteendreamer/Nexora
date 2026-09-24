package com.nexora.task.application.command;

import java.util.Map;

/**
 * 整体替换任务自定义字段取值的命令
 * （对应 {@code PUT /api/v1/tasks/{taskId}/custom-fields}）。
 *
 * <p>对应 {@code 04-api-contract.md} §10.2。M08 <strong>只编排，不存值</strong>：
 * 写入走 M04 的 {@code CustomFieldWriteFacade.replaceValues}（整体替换而非增量）。
 *
 * <p>{@code values} 为空映射 = 清空全部取值（合法）。
 *
 * @param values  字段标识 → 取值（{@code null} 或空表示清空）
 * @param version 乐观锁版本（必填）
 */
public record ReplaceTaskCustomFieldValuesCommand(Map<Long, String> values, Long version) {
}
