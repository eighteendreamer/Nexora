package com.nexora.task.application.command;

import java.util.List;

/**
 * 整体替换标签的命令（对应 {@code PUT /api/v1/tasks/{taskId}/labels}）。
 *
 * <p>对应 {@code 04-api-contract.md} §8.4。<strong>整体替换</strong>（幂等）。
 * {@code labelIds} 为空数组 = 清空全部标签（合法）。
 *
 * <p>校验：标签属于同项目（一次 {@code labelsOf} 比对）；数量 ≤ 10。
 *
 * @param version  乐观锁版本（必填）
 * @param labelIds 目标标签集合（可为空数组）
 */
public record ReplaceTaskLabelsCommand(Long version, List<Long> labelIds) {
}
