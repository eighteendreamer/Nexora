package com.nexora.testcase.application.command;

/**
 * 用例状态流转的命令（对应 {@code POST /api/v1/test-cases/{id}/{activate|deprecate|archive}}）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.7。<strong>一动作一端点</strong>：
 * 目标状态由<strong>端点</strong>决定（{@code activate} / {@code deprecate} / {@code archive}），
 * 而不是由请求体里的一个 {@code status} 字段决定。
 *
 * <p><strong>为什么不让客户端传目标状态</strong>：目标状态来自请求体时，
 * 「哪些流转合法」就变成客户端要理解的事；而服务端已经有一个状态机
 * （{@code TestCaseStatusPolicy}）。一动作一端点让<strong>端点名即意图</strong>，
 * 且权限点可以按端点区分（{@code testcase:archive} 独立于
 * {@code testcase:status:change}）。
 *
 * <p>⚠️ <strong>{@code archive} 是高危 + 二次确认</strong>：
 * 它是<strong>唯一不可逆的状态流转</strong>（{@code 02-domain-model.md} §3.2 的终态）。
 *
 * @param version   乐观锁版本（必填）
 * @param confirmed 是否已二次确认；<strong>只有 {@code archive} 需要</strong>
 *                  （其余两个端点忽略它；{@code archive} 时缺省或 {@code false} → 428）
 */
public record TransitionCommand(
        Long version,
        Boolean confirmed) {
}
