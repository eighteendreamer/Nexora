package com.nexora.project.application.command;

/**
 * 转移负责人命令（高危）。
 *
 * <p>对应 {@code 04-api-contract.md} §2.5。它是一个<strong>独立命令</strong>而不是
 * {@link UpdateProjectCommand} 的一个字段：转移负责人是「转移项目控制权」，
 * 需要独立的高危审计动作名与二次确认。混在 {@code PATCH} 里会让「改个名字」
 * 与「换负责人」走同一条审计动作，排查时无法区分（决策 D66）。
 *
 * @param newLeadEmployeeId  新负责人员工标识（必须是该项目 {@code ACTIVE} 成员）
 * @param keepOldLeadAsOwner 是否保留原负责人的 {@code OWNER} 角色；
 *                           {@code false} 时若他是唯一负责人则拒绝
 * @param confirmed          二次确认位（必为 {@code true}）
 */
public record TransferLeadCommand(
        Long newLeadEmployeeId,
        boolean keepOldLeadAsOwner,
        boolean confirmed) {
}
