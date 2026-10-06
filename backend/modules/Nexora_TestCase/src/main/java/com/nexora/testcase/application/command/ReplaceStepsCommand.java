package com.nexora.testcase.application.command;

import java.util.List;

/**
 * 替换用例步骤的命令（对应 {@code PUT /api/v1/test-cases/{id}/steps}）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.5。<strong>整体替换</strong>：
 * 提交完整列表，而不是增量修改（{@code 02-domain-model.md} §6.2 的约束 1）。
 *
 * <p><strong>为什么是 {@code PUT} 而不是 {@code PATCH}</strong>：
 * 整组替换的语义就是「这份列表<strong>就是</strong>全部步骤」——
 * 用 {@code PUT} 让「没传的步骤被删除」成为<strong>契约上可见</strong>的行为，
 * 而不是一个需要猜的约定。
 *
 * <p><strong>内容完全相同时不发事件</strong>（{@code 06-event-contract.md} §5.1）：
 * 由 {@code TestCaseStepList.hasSameContent} 判定，
 * 而不是由「客户端提交了就不发」——后者会让「反复点保存」产生大量空事件。
 *
 * @param steps   新步骤列表（可为空 = 清空；序号由服务端重排）
 * @param version 乐观锁版本（必填）
 */
public record ReplaceStepsCommand(
        List<CreateTestCaseCommand.StepInput> steps,
        Long version) {
}
