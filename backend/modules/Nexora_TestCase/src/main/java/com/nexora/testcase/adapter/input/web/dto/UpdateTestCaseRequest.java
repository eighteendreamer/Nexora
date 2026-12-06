package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.command.UpdateTestCaseCommand;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 更新测试用例请求（{@code PATCH /api/v1/test-cases/{id}}）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.6。
 *
 * <p>⚠️ <strong>「字段缺失」与「字段为 {@code null}」的区分用显式的
 * {@code clearXxx} 标志</strong>：Jackson 反序列化后，「请求体里没有这个字段」
 * 与「显式传 {@code null}」都是 {@code null}，<strong>在 record 上无法区分</strong>。
 *
 * <p>契约 §4.6 第 1 条要求「字段缺失 → 不改；字段为 {@code null} → 清空」，
 * 因此每个<strong>可清空</strong>的字段配一个 {@code clearXxx}：
 *
 * <table border="1">
 *   <caption>可清空性</caption>
 *   <tr><th>字段</th><th>可清空</th><th>为什么</th></tr>
 *   <tr><td>{@code title}</td><td>🔴 否</td><td>它是必填（库层 {@code NOT NULL}）</td></tr>
 *   <tr><td>{@code description} / {@code precondition} / {@code expectedResult}</td>
 *       <td>✅ 是</td><td>三列在库层都可空</td></tr>
 *   <tr><td>{@code priority}</td><td>✅ 是</td><td>可空列</td></tr>
 *   <tr><td>{@code testSuiteId}</td><td>✅ 是</td><td>清空 = 退回「未分组」</td></tr>
 * </table>
 *
 * @param title           新标题，可为 {@code null}
 * @param description     新描述，可为 {@code null}
 * @param clearDescription 是否清空描述
 * @param precondition    新前置条件，可为 {@code null}
 * @param clearPrecondition 是否清空前置条件
 * @param expectedResult  新用例级预期结果，可为 {@code null}
 * @param clearExpectedResult 是否清空预期结果
 * @param priority        新优先级，可为 {@code null}
 * @param clearPriority   是否清空优先级
 * @param testSuiteId     新套件，可为 {@code null}
 * @param clearTestSuite  是否退回「未分组」
 * @param version         乐观锁版本（必填）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record UpdateTestCaseRequest(
        @Size(max = 256, message = "用例标题不能超过 256 个字符")
        String title,

        @Size(max = 20000, message = "用例描述不能超过 20000 个字符")
        String description,

        Boolean clearDescription,

        @Size(max = 20000, message = "前置条件不能超过 20000 个字符")
        String precondition,

        Boolean clearPrecondition,

        @Size(max = 20000, message = "预期结果不能超过 20000 个字符")
        String expectedResult,

        Boolean clearExpectedResult,

        @Size(max = 32, message = "优先级编码不能超过 32 个字符")
        String priority,

        Boolean clearPriority,

        Long testSuiteId,

        Boolean clearTestSuite,

        @NotNull(message = "写请求必须携带版本号（乐观锁）")
        Long version,

        @Size(max = 32, message = "用例类型不能超过 32 个字符")
        String caseType,

        @Size(max = 32, message = "自动化状态不能超过 32 个字符")
        String automationStatus) {

    @SuppressWarnings("checkstyle:ParameterNumber")
    public UpdateTestCaseRequest(
            String title,
            String description,
            Boolean clearDescription,
            String precondition,
            Boolean clearPrecondition,
            String expectedResult,
            Boolean clearExpectedResult,
            String priority,
            Boolean clearPriority,
            Long testSuiteId,
            Boolean clearTestSuite,
            Long version) {
        this(title, description, clearDescription, precondition, clearPrecondition,
                expectedResult, clearExpectedResult, priority, clearPriority,
                testSuiteId, clearTestSuite, version, null, null);
    }

    /**
     * 转成应用层命令。
     */
    @SuppressWarnings("checkstyle:BooleanExpressionComplexity")
    public UpdateTestCaseCommand toCommand() {
        Set<String> presentFields = new LinkedHashSet<>();
        if (title != null) {
            presentFields.add(UpdateTestCaseCommand.FIELD_TITLE);
        }
        if (description != null || Boolean.TRUE.equals(clearDescription)) {
            presentFields.add(UpdateTestCaseCommand.FIELD_DESCRIPTION);
        }
        if (precondition != null || Boolean.TRUE.equals(clearPrecondition)) {
            presentFields.add(UpdateTestCaseCommand.FIELD_PRECONDITION);
        }
        if (expectedResult != null || Boolean.TRUE.equals(clearExpectedResult)) {
            presentFields.add(UpdateTestCaseCommand.FIELD_EXPECTED_RESULT);
        }
        if (priority != null || Boolean.TRUE.equals(clearPriority)) {
            presentFields.add(UpdateTestCaseCommand.FIELD_PRIORITY);
        }
        if (testSuiteId != null || Boolean.TRUE.equals(clearTestSuite)) {
            presentFields.add(UpdateTestCaseCommand.FIELD_TEST_SUITE_ID);
        }
        if (caseType != null) {
            presentFields.add(UpdateTestCaseCommand.FIELD_CASE_TYPE);
        }
        if (automationStatus != null) {
            presentFields.add(UpdateTestCaseCommand.FIELD_AUTOMATION_STATUS);
        }
        return new UpdateTestCaseCommand(
                presentFields,
                title,
                Boolean.TRUE.equals(clearDescription) ? null : description,
                Boolean.TRUE.equals(clearPrecondition) ? null : precondition,
                Boolean.TRUE.equals(clearExpectedResult) ? null : expectedResult,
                Boolean.TRUE.equals(clearPriority) ? null : priority,
                Boolean.TRUE.equals(clearTestSuite) ? null : testSuiteId,
                version,
                caseType,
                automationStatus);
    }
}
