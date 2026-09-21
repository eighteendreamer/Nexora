package com.nexora.requirement.application.command;

/**
 * 批准需求的命令。
 *
 * <p>对应 {@code 04-api-contract.md} §4.4。
 *
 * <p><strong>{@code asGovernor} 必须显式传 {@code true} 才能走代批路径</strong>：
 * 契约刻意<strong>不提供「自动判断」</strong>——显式传参让
 * 「我知道我在绕过四眼原则」成为一个<strong>有意识的操作</strong>，
 * 而不是一个「系统看我像管理员就替我决定」的隐式行为。
 *
 * @param version    乐观锁版本
 * @param confirmed  二次确认位（代批路径必填 {@code true}）
 * @param asGovernor 是否走「治理者代批」路径
 */
public record ApproveRequirementCommand(
        Long version,
        Boolean confirmed,
        Boolean asGovernor) {
}
