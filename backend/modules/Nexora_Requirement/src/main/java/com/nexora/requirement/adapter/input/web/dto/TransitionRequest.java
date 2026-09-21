package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.command.TransitionCommand;
import jakarta.validation.constraints.NotNull;

/**
 * 状态流转请求（{@code submit} / {@code start-review} / {@code resubmit} /
 * {@code start} / {@code complete}）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.2 / §4.3 / §4.5 / §4.6：这些动作的请求体
 * <strong>只有 {@code version}</strong>，没有其它字段。
 *
 * <p>五个动作共用一个请求类型而不是各写一个：它们的形状与校验完全相同
 * （只有 {@code version}），各写一份会让「加一个公共字段」需要改五处，
 * 而五处中漏改一处不会有任何编译错误。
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
