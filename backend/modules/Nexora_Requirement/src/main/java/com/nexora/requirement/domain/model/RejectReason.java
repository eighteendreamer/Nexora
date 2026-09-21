package com.nexora.requirement.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;

/**
 * 驳回理由（{@code reject} 时必填）。
 *
 * <p>约束：去首尾空白后非空、长度 ≤ 1000（与库层 {@code requirement.reject_reason
 * varchar(1000)} 一致）。「驳回必须有理由」在库层由
 * {@code ck_requirement_reject_reason} 兜底，本值对象是应用层的同一条规则。
 *
 * <p><strong>理由全文不进领域事件</strong>（{@code 02-domain-model.md} §11.2 禁令 3）：
 * 它可能含对个人的评价。事件里只放 {@code requirementId} 与时间。
 *
 * @param value 去首尾空白后的理由
 */
public record RejectReason(String value) {

    /** 理由最大长度，与库层 {@code requirement.reject_reason varchar(1000)} 一致。 */
    public static final int MAX_LENGTH = 1000;

    /**
     * 构造驳回理由并校验。
     *
     * @param value 原始理由
     * @throws NexoraException 去空白后为空或超长
     */
    public RejectReason {
        String trimmed = value == null ? null : value.trim();
        if (trimmed == null || trimmed.isEmpty()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_REJECT_REASON_REQUIRED, "驳回必须填写理由");
        }
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_REJECT_REASON_REQUIRED,
                    "驳回理由长度不能超过 " + MAX_LENGTH + "，实际：" + trimmed.length());
        }
        value = trimmed;
    }
}
