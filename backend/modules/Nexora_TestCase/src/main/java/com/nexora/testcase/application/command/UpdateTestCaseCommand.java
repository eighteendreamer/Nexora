package com.nexora.testcase.application.command;

import java.util.Set;

/**
 * 更新测试用例基本信息的命令（对应 {@code PATCH /api/v1/test-cases/{id}}）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.6。{@code PATCH} 语义：
 * <strong>只有 {@code presentFields} 里列出的字段会被修改</strong>。
 *
 * <p><strong>「不传」与「传 null」的区别</strong>由 {@code presentFields} 表达：
 * 字段不在集合里 = 不修改；在集合里且值为 {@code null} = 清空。
 *
 * <p><strong>刻意不含 {@code status} / {@code steps}</strong>：
 * 它们各有独立端点（{@code /activate}、{@code /steps}），
 * 因为它们的前置条件与审计动作不同——把它们藏进 {@code PATCH}
 * 会让「状态流转」与「内容替换」的语义丢失。
 *
 * <p>⚠️ <strong>{@code testSuiteId} <u>在</u>本命令里</strong>（{@code 04-api-contract.md}
 * §4.6 的请求体含它）：移动套件不是高危操作，也不改变用例的内容——
 * 它是「这条用例在哪个抽屉里」（{@code 02-domain-model.md} §7.2 的判据）。
 * ⚠️ 但它<strong>不触发新版本</strong>（D4b）。
 *
 * <p>⚠️ <strong>{@code description} / {@code precondition} / {@code expectedResult}
 * 变更会触发新版本</strong>（{@code precondition} 与 {@code expectedResult}；
 * 见 D4b 的关键变更边界），而 {@code title} / {@code description} / {@code priority} /
 * {@code testSuiteId} 不会。
 * 这个判断<strong>不在命令里</strong>，由 {@code TestCaseVersionPolicy} 唯一决定。
 *
 * @param presentFields  被提供的字段名集合（{@code FIELD_*} 常量）
 * @param title          新标题，可为 {@code null}（但**不可清空**）
 * @param description    新描述，可为 {@code null}
 * @param precondition   新前置条件，可为 {@code null}
 * @param expectedResult 新用例级预期结果，可为 {@code null}
 * @param priority       新优先级 code，可为 {@code null}
 * @param testSuiteId    新套件，可为 {@code null}（退回「未分组」）
 * @param version        乐观锁版本（必填）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record UpdateTestCaseCommand(
        Set<String> presentFields,
        String title,
        String description,
        String precondition,
        String expectedResult,
        String priority,
        Long testSuiteId,
        Long version,
        String caseType,
        String automationStatus) {

    @SuppressWarnings("checkstyle:ParameterNumber")
    public UpdateTestCaseCommand(
            Set<String> presentFields,
            String title,
            String description,
            String precondition,
            String expectedResult,
            String priority,
            Long testSuiteId,
            Long version) {
        this(presentFields, title, description, precondition, expectedResult, priority,
                testSuiteId, version, null, null);
    }

    /** 字段名：标题。 */
    public static final String FIELD_TITLE = "title";

    /** 字段名：描述。 */
    public static final String FIELD_DESCRIPTION = "description";

    /** 字段名：前置条件（**触发新版本**）。 */
    public static final String FIELD_PRECONDITION = "precondition";

    /** 字段名：用例级预期结果（**触发新版本**）。 */
    public static final String FIELD_EXPECTED_RESULT = "expectedResult";

    /** 字段名：优先级。 */
    public static final String FIELD_PRIORITY = "priority";

    /** 字段名：所属套件（**不触发新版本**）。 */
    public static final String FIELD_TEST_SUITE_ID = "testSuiteId";

    /** 字段名：用例类型。 */
    public static final String FIELD_CASE_TYPE = "caseType";

    /** 字段名：自动化状态。 */
    public static final String FIELD_AUTOMATION_STATUS = "automationStatus";
}
