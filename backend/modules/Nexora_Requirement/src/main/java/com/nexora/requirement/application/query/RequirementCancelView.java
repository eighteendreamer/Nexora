package com.nexora.requirement.application.query;

import java.time.Instant;

/**
 * 取消需求的结果读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §4.7。
 *
 * <p><strong>{@code cascadedCount} 让级联副作用可见</strong>：与移动的
 * {@code affectedDescendants} 同一理由——「一次操作改了 8 条需求」必须被用户看到，
 * 而不是只看到「取消成功」。
 *
 * <p><strong>为什么不回完整详情</strong>：取消是一个动作，它的响应回答
 * 「这次动作做了什么」；需要完整详情的一方再调 {@code GET /requirements/{id}}。
 *
 * @param id              需求标识
 * @param status          取消后的状态（{@code CANCELLED}）
 * @param cancelledAt     取消时间
 * @param cancelledReason 取消理由
 * @param cascadedCount   被一并取消的后代数量
 * @param version         乐观锁版本（加载时的值；库层已 +1）
 */
public record RequirementCancelView(
        Long id,
        String status,
        Instant cancelledAt,
        String cancelledReason,
        int cascadedCount,
        long version) {
}
