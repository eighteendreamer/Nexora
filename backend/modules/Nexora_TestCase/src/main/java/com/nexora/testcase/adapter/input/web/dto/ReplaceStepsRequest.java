package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.command.CreateTestCaseCommand;
import com.nexora.testcase.application.command.ReplaceStepsCommand;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 替换用例步骤请求（{@code PUT /api/v1/test-cases/{id}/steps}）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.5。<strong>整体替换</strong>。
 *
 * <p><strong>为什么是 {@code PUT} 而不是 {@code PATCH}</strong>：
 * 整组替换的语义就是「这份列表<strong>就是</strong>全部步骤」——
 * 用 {@code PUT} 让「没传的步骤被删除」成为<strong>契约上可见</strong>的行为。
 *
 * @param steps   新步骤列表（可为空 = 清空；序号由服务端重排）
 * @param version 乐观锁版本（必填）
 */
public record ReplaceStepsRequest(
        @Valid
        List<CreateTestCaseRequest.StepInput> steps,

        @NotNull(message = "写请求必须携带版本号（乐观锁）")
        Long version) {

    /**
     * 转成应用层命令。
     *
     * <p>⚠️ <strong>这里必须做一次类型映射</strong>：DTO 的
     * {@link CreateTestCaseRequest.StepInput}（带校验注解）与应用层的
     * {@link com.nexora.testcase.application.command.CreateTestCaseCommand.StepInput}
     * <strong>是两个类型</strong>——让 DTO 直接依赖应用层的命令对象
     * 会把「校验注解」带进应用层（那是 Web 层的关注点）。
     *
     * @return 替换命令
     */
    public ReplaceStepsCommand toCommand() {
        List<CreateTestCaseCommand.StepInput> inputs = steps == null
                ? null
                : steps.stream()
                        .map(step -> new CreateTestCaseCommand.StepInput(
                                step.action(), step.testData(), step.expectedResult()))
                        .toList();
        return new ReplaceStepsCommand(inputs, version);
    }
}
