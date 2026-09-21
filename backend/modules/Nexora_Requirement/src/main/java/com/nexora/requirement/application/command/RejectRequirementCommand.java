package com.nexora.requirement.application.command;

/**
 * 驳回需求的命令。
 *
 * <p>对应 {@code 04-api-contract.md} §4.4。
 *
 * <p><strong>{@code rejectReason} 全文不进审计的 {@code detail}</strong>
 * （{@code 01-module-design.md} §10）：理由可能含对个人的评价。
 * 审计只记「填了理由」这个事实。
 *
 * @param rejectReason 驳回理由（必填，1–1000 字符）
 * @param version      乐观锁版本
 */
public record RejectRequirementCommand(String rejectReason, Long version) {
}
