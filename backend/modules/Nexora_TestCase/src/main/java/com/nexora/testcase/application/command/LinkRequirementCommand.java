package com.nexora.testcase.application.command;

/**
 * 关联 / 解除关联需求的命令（对应 {@code PUT /api/v1/test-cases/{id}/requirement}）。
 *
 * <p>对应 {@code 04-api-contract.md} §8.1。<strong>本模块最重要的两个端点之一</strong>。
 *
 * <p>⚠️ <strong>{@code present} 是「字段缺失」与「字段为 null」的区分</strong>
 * （{@code 02-domain-model.md} §9.1.3 的决策 D30）：
 * <ul>
 *   <li>{@code present = false}（请求体里<strong>没有</strong> {@code requirementId}）
 *       → <strong>不改这一列</strong></li>
 *   <li>{@code present = true} 且 {@code requirementId = null}
 *       → <strong>清空</strong>（解除关联）</li>
 * </ul>
 *
 * <p><strong>为什么这与 M08 不同</strong>：M08 的关联是<strong>多对多集合</strong>，
 * 整体替换是自然的（缺失即清空）；M09 的关联是<strong>两个可空列</strong>，
 * 「我只想改任务关联，不想动需求关联」是常见诉求——
 * 统一成「缺失即清空」会<strong>误清空另一列</strong>。
 *
 * @param requirementId 需求标识；{@code present = true} 时为 {@code null} 表示解除关联
 * @param present       请求体里是否提供了 {@code requirementId}
 * @param version       乐观锁版本（必填）
 */
public record LinkRequirementCommand(
        Long requirementId,
        boolean present,
        Long version) {
}
