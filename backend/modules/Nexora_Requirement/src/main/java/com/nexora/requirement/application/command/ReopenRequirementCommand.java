package com.nexora.requirement.application.command;

/**
 * 重开需求的命令（{@code DONE → IN_PROGRESS}，<strong>高危</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.6。重开会清空 {@code completedAt}——
 * 它是「完成」这一历史事实的撤销，因此需要二次确认（缺 {@code confirmed} 返回 428）。
 *
 * @param version   乐观锁版本
 * @param confirmed 二次确认位
 */
public record ReopenRequirementCommand(Long version, Boolean confirmed) {
}
