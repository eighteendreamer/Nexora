package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.command.MoveRequirementCommand;
import jakarta.validation.constraints.NotNull;

/**
 * 移动需求请求（<strong>高危</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.5。
 *
 * <p><strong>{@code newParentId} 的「传 null」与「不传」必须能区分</strong>：
 * 前者是「提升为根」，后者是「没说清楚」（返回 400）。纯 {@code null} 无法表达，
 * 因此用显式的 {@code parentProvided} 标志——与
 * {@link UpdateRequirementRequest} 的 {@code clearXxx} 同一手法。
 *
 * @param newParentId      新父需求标识，可为 {@code null}（提升为根，但必须置 {@code parentProvided = true}）
 * @param parentProvided   是否显式提供了目标父（{@code true} 表示「已明确目标」）
 * @param version          乐观锁版本，必填
 * @param confirmed        是否已二次确认，必填 {@code true}
 */
public record MoveRequirementRequest(
        Long newParentId,
        Boolean parentProvided,
        @NotNull(message = "移动需求必须提供 version（乐观锁）")
        Long version,
        Boolean confirmed) {

    /**
     * 转成应用层命令。
     *
     * <p>未提供 {@code parentProvided} 时按 {@code false} 处理（返回 400），
     * 而不是「猜成提升为根」——猜错会把一棵子树挪到根下，而用户以为自己只是改了个名字。
     *
     * @return 移动命令
     */
    public MoveRequirementCommand toCommand() {
        return new MoveRequirementCommand(
                Boolean.TRUE.equals(parentProvided), newParentId, version, confirmed);
    }
}
