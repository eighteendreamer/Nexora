package com.nexora.requirement.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;

/**
 * 取消理由（{@code cancel} 时必填）。
 *
 * <p>约束：去首尾空白后非空、长度 ≤ 1000（与库层 {@code requirement.cancelled_reason
 * varchar(1000)} 一致）。
 *
 * <p><strong>「取消必须有理由」是刻意保留的摩擦</strong>：{@code CANCELLED} 是终态
 * （不可复活），且级联取消会一并终止未终态的子需求——要求一句理由，
 * 是让「取消」成为一个有意识的操作，而不是误点。
 * 与「重开需求 / 治理者代批需要二次确认」同一思路。
 *
 * @param value 去首尾空白后的理由
 */
public record CancelReason(String value) {

    /** 理由最大长度，与库层 {@code requirement.cancelled_reason varchar(1000)} 一致。 */
    public static final int MAX_LENGTH = 1000;

    /**
     * 构造取消理由并校验。
     *
     * @param value 原始理由
     * @throws NexoraException 去空白后为空或超长
     */
    public CancelReason {
        String trimmed = value == null ? null : value.trim();
        if (trimmed == null || trimmed.isEmpty()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_CANCEL_REASON_REQUIRED, "取消必须填写理由");
        }
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_CANCEL_REASON_REQUIRED,
                    "取消理由长度不能超过 " + MAX_LENGTH + "，实际：" + trimmed.length());
        }
        value = trimmed;
    }
}
