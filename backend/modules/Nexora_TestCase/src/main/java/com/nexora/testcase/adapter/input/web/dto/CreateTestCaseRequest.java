package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.command.CreateTestCaseCommand;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 创建测试用例请求（{@code POST /api/v1/test-projects/{id}/test-cases}）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.1。
 *
 * <p><strong>新用例恒为 {@code DRAFT}</strong>：没有 {@code status} 字段——
 * 允许「创建即 ACTIVE」会让「至少 1 个步骤」这个前提被绕过。
 *
 * <p><strong>{@code DRAFT} 允许 0 个步骤</strong>：真实用法是
 * 「先建个空壳记下来，回头补」。
 *
 * <p>⚠️ <strong>正文长度上限在 DTO 与领域层各校验一次</strong>：
 * DTO 的 {@code @Size} 让非法输入在<strong>参数绑定阶段</strong>就被拒
 * （返回本模块的 400 形状），领域层的校验是<strong>兜底</strong>——
 * 防止将来有别的入口（如批量导入）绕过 DTO。
 *
 * @param testSuiteId    所属套件，可为 {@code null}（未分组）
 * @param title          标题（必填，1–256）
 * @param description    描述，可为 {@code null}（≤ 20000）
 * @param precondition   前置条件，可为 {@code null}（≤ 20000）。**常含测试账号密码**
 * @param expectedResult 用例级预期结果，可为 {@code null}（≤ 20000）
 * @param priority       M04 {@code PRIORITY} 字典的 item code，可为 {@code null}
 * @param steps          初始步骤，可为 {@code null} 或空
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CreateTestCaseRequest(
        Long testSuiteId,

        @NotBlank(message = "用例标题不能为空")
        @Size(max = 256, message = "用例标题不能超过 256 个字符")
        String title,

        @Size(max = 20000, message = "用例描述不能超过 20000 个字符")
        String description,

        @Size(max = 20000, message = "前置条件不能超过 20000 个字符")
        String precondition,

        @Size(max = 20000, message = "预期结果不能超过 20000 个字符")
        String expectedResult,

        @Size(max = 32, message = "优先级编码不能超过 32 个字符")
        String priority,

        @Valid
        List<StepInput> steps,

        @Size(max = 32, message = "用例类型不能超过 32 个字符")
        String caseType,

        @Size(max = 32, message = "自动化状态不能超过 32 个字符")
        String automationStatus) {

    public CreateTestCaseRequest(
            Long testSuiteId,
            String title,
            String description,
            String precondition,
            String expectedResult,
            String priority,
            List<StepInput> steps) {
        this(testSuiteId, title, description, precondition, expectedResult, priority, steps,
                null, null);
    }

    /**
     * 转成应用层命令。
     */
    public CreateTestCaseCommand toCommand(long testProjectId) {
        List<CreateTestCaseCommand.StepInput> stepInputs = steps == null
                ? null
                : steps.stream()
                        .map(step -> new CreateTestCaseCommand.StepInput(
                                step.action(), step.testData(), step.expectedResult()))
                        .toList();
        return new CreateTestCaseCommand(
                testProjectId,
                testSuiteId,
                title,
                description,
                precondition,
                expectedResult,
                priority,
                stepInputs,
                caseType,
                automationStatus);
    }

    /**
     * 步骤输入（<strong>不含 {@code stepNo}</strong>）。
     *
     * <p>序号由服务端按列表顺序重排——让客户端传序号会让
     * 「序号连续」这条不变式变成可被伪造的输入。
     *
     * @param action         操作描述（必填，1–2000）
     * @param testData       测试数据，可为 {@code null}（≤ 2000）
     * @param expectedResult 本步预期结果（**必填**，1–2000）
     */
    public record StepInput(
            @NotBlank(message = "步骤的操作不能为空")
            @Size(max = 2000, message = "单步内容不能超过 2000 个字符")
            String action,

            @Size(max = 2000, message = "单步内容不能超过 2000 个字符")
            String testData,

            @NotBlank(message = "每一步的预期结果不能为空")
            @Size(max = 2000, message = "单步内容不能超过 2000 个字符")
            String expectedResult) {
    }
}
