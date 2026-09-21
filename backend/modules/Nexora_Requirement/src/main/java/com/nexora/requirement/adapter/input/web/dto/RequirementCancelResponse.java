package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.query.RequirementCancelView;
import java.time.Instant;

/**
 * 取消需求响应。
 *
 * <p>对应 {@code 04-api-contract.md} §4.7。
 *
 * <p><strong>{@code cascadedCount} 必须回传</strong>：级联取消会一次终止多条需求，
 * 用户必须知道「我这一下影响了多少条」。它与移动的
 * {@code affectedDescendants} 是同一类「让批量副作用可见」的字段。
 *
 * <p><strong>{@code cancelledReason} 回显</strong>：理由受需求可见性约束，
 * 能取消的人当然能看见它。
 *
 * @param id              需求标识
 * @param status          取消后的状态（恒为 {@code CANCELLED}）
 * @param cancelledAt     取消时间
 * @param cancelledReason 取消理由
 * @param cascadedCount   被级联取消的后代数量
 * @param version         取消后的乐观锁版本
 */
public record RequirementCancelResponse(
        Long id,
        String status,
        Instant cancelledAt,
        String cancelledReason,
        int cascadedCount,
        long version) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static RequirementCancelResponse from(RequirementCancelView view) {
        return new RequirementCancelResponse(
                view.id(),
                view.status(),
                view.cancelledAt(),
                view.cancelledReason(),
                view.cascadedCount(),
                view.version());
    }
}
