package com.nexora.project.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 转移负责人请求（<strong>高危</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §2.5。独立成接口而不是 {@code PATCH} 的一个字段：
 * 转移项目控制权需要独立的<strong>高危审计动作名</strong>与二次确认，
 * 混在 {@code PATCH} 里会让「改个名字」与「换负责人」走同一条审计动作，
 * 排查时无法区分（决策 D66）。
 *
 * @param newLeadEmployeeId   新负责人员工标识，必须是该项目的 {@code ACTIVE} 成员
 * @param keepOldLeadAsOwner  {@code true}（默认）保留原负责人为 {@code OWNER}；
 *                            {@code false} 时降为 {@code MEMBER}（他是唯一负责人则拒绝）
 * @param confirmed           二次确认位，必填且须为 {@code true}
 */
public record TransferLeadRequest(
        @NotNull(message = "必须指定新的负责人") Long newLeadEmployeeId,
        Boolean keepOldLeadAsOwner,
        @NotNull(message = "转移项目负责人必须二次确认") Boolean confirmed) {
}
