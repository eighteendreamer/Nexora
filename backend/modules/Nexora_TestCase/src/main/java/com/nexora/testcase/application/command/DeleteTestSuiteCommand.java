package com.nexora.testcase.application.command;

/**
 * 删除测试套件的命令（对应 {@code DELETE /api/v1/test-suites/{id}}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.5。<strong>高危 + 二次确认</strong>。
 *
 * <p>⚠️ <strong>删除会改变其下用例的归属</strong>：套件下的用例会被退回「未分组」
 * （{@code test_suite_id = NULL}），而<strong>不是</strong>被删除。
 * 两步走的顺序不可调换（{@code 03-database-design.md} §3.3）。
 *
 * <p>⚠️ <strong>调用方必须先调 {@code deletion-impact} 拿到影响预览</strong>：
 * 若预览失败，<strong>前端必须禁用确认按钮，不降级为「直接确认」</strong>
 * （{@code 01-module-design.md} §9 的判据：降级的底线是
 * 「不可逆操作不能在没有完整信息时执行」）。
 *
 * @param version   乐观锁版本（必填）
 * @param confirmed 是否已二次确认（{@code true} 才放行；缺省或 {@code false} → 428）
 */
public record DeleteTestSuiteCommand(
        Long version,
        Boolean confirmed) {
}
