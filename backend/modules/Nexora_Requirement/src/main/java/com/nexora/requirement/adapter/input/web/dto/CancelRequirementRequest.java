package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.command.CancelRequirementCommand;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 取消需求请求（<strong>高危</strong>，需二次确认，支持级联）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.7。
 *
 * <p><strong>{@code cascadeCancel} 的两种行为必须在文档里说清</strong>（契约 §4.7）：
 * {@code false}（默认）时子需求保持原状态（它们仍可被推进——「需求树是范围分解，
 * 不是执行单元」）；{@code true} 时同事务内把未终态的后代一并取消，
 * 逐条写变更记录与审计。
 *
 * <p><strong>{@code confirmed} 用包装类型</strong>：缺少字段与显式传 {@code false}
 * 在 JSON 里是两种输入，用原始类型会把「没传」静默读成 {@code false}，
 * 于是「漏传确认」与「明确不确认」返回同一个 428。
 *
 * @param cancelReason  取消理由（1–1000），必填
 * @param cascadeCancel 是否级联取消未终态的后代
 * @param version       乐观锁版本，必填
 * @param confirmed     是否已二次确认，必填 {@code true}
 */
public record CancelRequirementRequest(
        @NotNull(message = "取消理由不能为空")
        @Size(max = 1000, message = "取消理由不能超过 1000 个字符")
        String cancelReason,
        Boolean cascadeCancel,
        @NotNull(message = "取消必须提供 version（乐观锁）")
        Long version,
        Boolean confirmed) {

    /**
     * 转成应用层命令。
     *
     * @return 取消命令
     */
    public CancelRequirementCommand toCommand() {
        return new CancelRequirementCommand(cancelReason, cascadeCancel, version, confirmed);
    }
}
