package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.TransitionCommand;
import jakarta.validation.constraints.NotNull;

/**
 * 状态流转请求（{@code start} / {@code submit-review} / {@code complete} / {@code verify}）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.1：这四个动作的请求体<strong>只有
 * {@code version}</strong>，没有其它字段（{@code verify} 也不要求二次确认，
 * 它靠四眼原则把关，见决策 D51）。
 *
 * <p>四个动作共用一个请求类型而不是各写一个：它们的形状与校验完全相同
 * （只有 {@code version}），各写一份会让「加一个公共字段」需要改四处，
 * 而四处中漏改一处不会有任何编译错误。
 *
 * @param version 乐观锁版本，必填
 */
public record TransitionRequest(
        @NotNull(message = "状态流转必须提供 version（乐观锁）")
        Long version) {

    /**
     * 转成应用层命令。
     *
     * @return 流转命令
     */
    public TransitionCommand toCommand() {
        return new TransitionCommand(version);
    }
}
