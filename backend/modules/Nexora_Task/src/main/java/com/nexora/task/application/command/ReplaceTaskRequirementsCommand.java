package com.nexora.task.application.command;

import java.util.List;

/**
 * 整体替换关联需求的命令（对应 {@code PUT /api/v1/tasks/{taskId}/requirements}）。
 *
 * <p>对应 {@code 04-api-contract.md} §8.2。<strong>整体替换</strong>：
 * 删掉不在列表里的、插入新增的（幂等）。
 *
 * <p>{@code requirementIds} 为空数组 = 清空全部关联（合法）。
 *
 * <p>逐条校验（全部失败即 400/404/409）：需求存在且可见 / 同项目 /
 * 项目非空（草稿不允许关联） / 需求可写 / 数量 ≤ 20。
 *
 * @param version        乐观锁版本（必填）
 * @param requirementIds 目标关联需求集合（可为空数组）
 */
public record ReplaceTaskRequirementsCommand(Long version, List<Long> requirementIds) {
}
