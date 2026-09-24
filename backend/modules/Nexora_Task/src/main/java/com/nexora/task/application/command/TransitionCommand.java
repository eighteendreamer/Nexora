package com.nexora.task.application.command;

/**
 * 无理由的状态流转命令（{@code start} / {@code submit-review} / {@code complete}）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.1。这三个动作不需要理由
 * （{@code request-changes} / {@code cancel} / {@code reopen} 各有自己的命令）。
 *
 * <p>请求体里出现 {@code reason} 字段会被拒绝（400）——契约 §4.1 明确
 * 「其它（<strong>不接受</strong>该字段）」。该判定在请求 DTO 层。
 *
 * @param version 乐观锁版本（必填）
 */
public record TransitionCommand(Long version) {
}
