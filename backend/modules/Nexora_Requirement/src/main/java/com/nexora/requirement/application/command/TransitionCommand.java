package com.nexora.requirement.application.command;

/**
 * 需求状态流转的命令（无附加字段的动作）。
 *
 * <p>服务于 {@code submit} / {@code start-review} / {@code resubmit} /
 * {@code start} / {@code complete} 五个动作——它们只需要乐观锁版本，
 * 没有任何动作专属字段（契约 §4.2 / §4.3 / §4.5 / §4.6）。
 *
 * <p><strong>为什么不合并成一个 {@code TransitionCommand(status)}</strong>：
 * 契约 §4.1 明确「一个动作一个端点」——每个动作有自己的权限点与审计动作名。
 * 端点是 9 个，但<strong>流转规则只有一处</strong>（{@code RequirementStatusPolicy}）。
 *
 * @param version 乐观锁版本
 */
public record TransitionCommand(Long version) {
}
