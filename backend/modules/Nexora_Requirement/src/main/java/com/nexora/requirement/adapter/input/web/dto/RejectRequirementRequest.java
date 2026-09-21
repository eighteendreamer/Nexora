package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.command.RejectRequirementCommand;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 驳回需求请求。
 *
 * <p>对应 {@code 04-api-contract.md} §4.4。
 *
 * <p><strong>理由必填且长度受限</strong>：库层 {@code ck_requirement_reject_reason}
 * 要求 {@code REJECTED} 时理由非空，而 {@code 02-domain-model.md} 把上限钉在 1000。
 * 这里的 {@code @Size} 只是把明显超长的输入挡在进入用例之前；
 * 真正的判定在 {@code RejectReason} 值对象里（它同时做 trim 后非空校验）。
 *
 * <p><strong>理由不会进入审计明细</strong>：它可能含对个人的评价，
 * 而审计表是长期保留的。审计只记「填了理由」这个事实。
 *
 * @param rejectReason 驳回理由（1–1000），必填
 * @param version      乐观锁版本，必填
 */
public record RejectRequirementRequest(
        @NotNull(message = "驳回理由不能为空")
        @Size(max = 1000, message = "驳回理由不能超过 1000 个字符")
        String rejectReason,
        @NotNull(message = "驳回必须提供 version（乐观锁）")
        Long version) {

    /**
     * 转成应用层命令。
     *
     * @return 驳回命令
     */
    public RejectRequirementCommand toCommand() {
        return new RejectRequirementCommand(rejectReason, version);
    }
}
