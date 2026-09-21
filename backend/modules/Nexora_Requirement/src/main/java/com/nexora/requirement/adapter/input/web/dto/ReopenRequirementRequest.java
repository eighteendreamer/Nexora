package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.command.ReopenRequirementCommand;
import jakarta.validation.constraints.NotNull;

/**
 * 重开需求请求（<strong>高危</strong>，需二次确认）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.6。重开会<strong>清空 {@code completedAt}</strong>
 * ——它是「完成」这一历史事实的撤销，因此要确认。
 *
 * @param version   乐观锁版本，必填
 * @param confirmed 是否已二次确认，必填 {@code true}
 */
public record ReopenRequirementRequest(
        @NotNull(message = "重开必须提供 version（乐观锁）")
        Long version,
        Boolean confirmed) {

    /**
     * 转成应用层命令。
     *
     * @return 重开命令
     */
    public ReopenRequirementCommand toCommand() {
        return new ReopenRequirementCommand(version, confirmed);
    }
}
