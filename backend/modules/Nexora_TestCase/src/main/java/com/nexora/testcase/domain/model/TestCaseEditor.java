package com.nexora.testcase.domain.model;

import java.util.Set;

/**
 * 用例基本信息更新的<strong>编辑意图</strong>（值对象）。
 *
 * <p>依据 {@code 04-api-contract.md} §4.6 的第 1 条：
 * <strong>「字段<u>缺失</u> → 不改；字段为 {@code null} → 清空」</strong>。
 *
 * <p><strong>为什么必须有一个「哪些字段被提供了」的集合</strong>：
 * 只用「{@code null} 表示不改」无法表达「清空」——
 * 而 {@code description} / {@code precondition} / {@code expectedResult} /
 * {@code priority} 在库层都是<strong>可空列</strong>，用户确实需要能清空它们。
 * 反过来，只用「{@code null} 表示清空」则无法表达「不改」，
 * 会让「我只想改标题」变成「把其余四项都清空」。
 * <strong>两种语义都需要，因此必须有一个显式的集合来区分。</strong>
 *
 * <p>⚠️ <strong>与 M08 的 {@code TaskEditor} 同形</strong>，但刻意不共用：
 * 两者的字段集合不同（M09 有 {@code precondition} 与用例级 {@code expectedResult}，
 * 没有 {@code dueDate} / {@code estimatedHours}），
 * 且它们各自是所在模块的<strong>领域类型</strong>——
 * 跨模块共用会让「加一个字段」变成两个模块的联合改动。
 *
 * <p><strong>不含 {@code status} / {@code steps} / {@code requirementId} /
 * {@code taskId}</strong>：它们各有独立端点，因为<strong>前置条件与审计动作不同</strong>
 * （状态流转要走状态机、步骤是整组替换、关联要跨模块校验）。
 * 把它们藏进本对象会让这些差异丢失。
 *
 * @param presentFields  被提供的字段名集合（本类的 {@code FIELD_*} 常量）
 * @param title          新标题；在集合里且为 {@code null} 时<strong>非法</strong>（标题不可为空）
 * @param description    新描述；在集合里且为 {@code null} 表示清空
 * @param precondition   新前置条件；在集合里且为 {@code null} 表示清空
 * @param expectedResult 新用例级预期结果；在集合里且为 {@code null} 表示清空
 * @param priority       新优先级 code；在集合里且为 {@code null} 表示清空
 * @param testSuiteId    新套件；在集合里且为 {@code null} 表示退回「未分组」
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record TestCaseEditor(
        Set<String> presentFields,
        String title,
        String description,
        String precondition,
        String expectedResult,
        String priority,
        Long testSuiteId,
        String caseType,
        String automationStatus) {

    /** 字段名：标题（**不可清空**）。 */
    public static final String FIELD_TITLE = "title";

    /** 字段名：描述。 */
    public static final String FIELD_DESCRIPTION = "description";

    /** 字段名：前置条件（**触发新版本**）。 */
    public static final String FIELD_PRECONDITION = "precondition";

    /** 字段名：用例级预期结果（**触发新版本**）。 */
    public static final String FIELD_EXPECTED_RESULT = "expectedResult";

    /** 字段名：优先级。 */
    public static final String FIELD_PRIORITY = "priority";

    /** 字段名：所属套件（**不触发新版本**——它是「在哪个抽屉里」，不是内容）。 */
    public static final String FIELD_TEST_SUITE_ID = "testSuiteId";

    /** 字段名：用例类型。 */
    public static final String FIELD_CASE_TYPE = "caseType";

    /** 字段名：自动化状态。 */
    public static final String FIELD_AUTOMATION_STATUS = "automationStatus";

    public TestCaseEditor(
            Set<String> presentFields,
            String title,
            String description,
            String precondition,
            String expectedResult,
            String priority,
            Long testSuiteId) {
        this(presentFields, title, description, precondition, expectedResult, priority,
                testSuiteId, null, null);
    }

    /**
     * 构造并归一化字段名集合。
     */
    public TestCaseEditor {
        presentFields = presentFields == null ? Set.of() : Set.copyOf(presentFields);
    }

    /**
     * 请求体里是否提供了某个字段。
     *
     * <p><strong>这是「缺失」与「为 null」的唯一判据</strong>：
     * 调用方不得写 {@code value != null} 来判断「要不要改」——
     * 那会把「清空」误判成「不改」，而<strong>用户会看到自己删掉的描述又回来了</strong>。
     *
     * @param field 字段名
     * @return 提供返回 {@code true}
     */
    public boolean presents(String field) {
        return presentFields.contains(field);
    }

    /**
     * 是否提供了任何字段。
     *
     * @return 一个字段都没提供时返回 {@code true}
     */
    public boolean isEmpty() {
        return presentFields.isEmpty();
    }
}
