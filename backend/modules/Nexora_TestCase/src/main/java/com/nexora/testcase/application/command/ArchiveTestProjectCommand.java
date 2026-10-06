package com.nexora.testcase.application.command;

/**
 * 归档测试项目的命令（对应 {@code POST /api/v1/test-projects/{id}/archive}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.3。<strong>高危 + 二次确认</strong>。
 *
 * <p>⚠️ <strong>归档是单向的</strong>：没有「取消归档」端点
 * （{@code 02-domain-model.md} §4.3 解释了为什么不批量改用例状态——
 * 批量改会让「取消归档时无法知道哪些用例原本就是归档的」）。
 *
 * @param version   乐观锁版本（必填）
 * @param confirmed 是否已二次确认（{@code true} 才放行；缺省或 {@code false} → 428）
 */
public record ArchiveTestProjectCommand(
        Long version,
        Boolean confirmed) {
}
