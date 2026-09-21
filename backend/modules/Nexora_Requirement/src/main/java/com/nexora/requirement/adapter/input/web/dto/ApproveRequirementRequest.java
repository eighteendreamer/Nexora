package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.command.ApproveRequirementCommand;
import jakarta.validation.constraints.NotNull;

/**
 * 批准需求请求（<strong>高危</strong>，含治理者代批通道）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.4。
 *
 * <p><strong>{@code asGovernor} 必须显式传 {@code true}</strong> 才能走代批路径
 * （绕过四眼原则的唯一例外）：契约明确「不提供自动判断」——
 * 显式传参让「我知道我在绕过四眼原则」成为一个<strong>有意识的操作</strong>。
 *
 * @param version    乐观锁版本，必填
 * @param confirmed  是否已二次确认（走代批路径时必填 {@code true}）
 * @param asGovernor 是否以治理者身份代批
 */
public record ApproveRequirementRequest(
        @NotNull(message = "批准必须提供 version（乐观锁）")
        Long version,
        Boolean confirmed,
        Boolean asGovernor) {

    /**
     * 转成应用层命令。
     *
     * @return 批准命令
     */
    public ApproveRequirementCommand toCommand() {
        return new ApproveRequirementCommand(version, confirmed, asGovernor);
    }
}
