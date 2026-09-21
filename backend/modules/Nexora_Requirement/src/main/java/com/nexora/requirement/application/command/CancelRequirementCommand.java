package com.nexora.requirement.application.command;

/**
 * 取消需求的命令（<strong>高危</strong>，支持级联）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.7。
 *
 * <p><strong>{@code cascadeCancel} 的两种行为</strong>：
 * {@code false}（默认）时子需求保持原状态——它们<strong>仍然可以被推进</strong>
 * （{@code 01-module-design.md} §4.3.5：「需求树是范围分解，不是执行单元」）；
 * {@code true} 时同事务内把未终态的后代全部取消，逐条写变更记录与审计。
 *
 * @param cancelReason  取消理由（必填，1–1000 字符）
 * @param cascadeCancel 是否级联取消未终态的后代
 * @param version       乐观锁版本
 * @param confirmed     二次确认位
 */
public record CancelRequirementCommand(
        String cancelReason,
        Boolean cascadeCancel,
        Long version,
        Boolean confirmed) {
}
