package com.nexora.testcase.application.command;

/**
 * 移动测试套件的命令（对应 {@code POST /api/v1/test-suites/{id}/move}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.4。<strong>高危 + 二次确认</strong>。
 *
 * <p>⚠️ <strong>它同时改该套件的整棵子树</strong>（前缀替换 SQL），
 * 因此「影响面」不是一个节点而是一批节点——这正是它被判为高危的原因。
 *
 * @param newParentId 新父套件，可为 {@code null}（提升为根套件）
 * @param version     乐观锁版本（必填）
 * @param confirmed   是否已二次确认（{@code true} 才放行；缺省或 {@code false} → 428）
 */
public record MoveTestSuiteCommand(
        Long newParentId,
        Long version,
        Boolean confirmed) {
}
