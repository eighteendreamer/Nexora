package com.nexora.testcase.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link TestCase} 聚合根的单元测试。
 *
 * <p>覆盖 {@code 02-domain-model.md} §§2–3 与 §9 的关键不变式：
 * <ul>
 *   <li>创建恒为 {@code DRAFT}，且不接受 {@code status} 参数</li>
 *   <li>状态流转「先校验、后副作用」</li>
 *   <li>{@code ACTIVE} 需要至少 1 步（但 {@code DRAFT} 不需要）</li>
 *   <li>归档后内容不可改</li>
 *   <li>{@code PATCH} 语义：「字段缺失」与「字段为 {@code null}」</li>
 *   <li>值未变时不进变更集（决定发不发事件）</li>
 *   <li>两个 {@code version} 的分工</li>
 * </ul>
 */
class TestCaseTest {

    private static final long TENANT = 1L;
    private static final long PROJECT = 34L;
    private static final long TEST_PROJECT = 12L;
    private static final Instant NOW = Instant.parse("2026-09-30T02:00:00Z");

    @Test
    @DisplayName("创建：恒为 DRAFT，两个版本号都为 0")
    void 创建() {
        TestCase testCase = newCase();
        assertThat(testCase.status())
                .as("新用例恒为 DRAFT——允许「创建即 ACTIVE」会让「至少 1 步」被绕过")
                .isEqualTo(TestCaseStatus.DRAFT);
        assertThat(testCase.version()).isZero();
        assertThat(testCase.currentVersionNo())
                .as("0 表示「还没生成过任何版本」——第一个版本由第一次关键变更产生")
                .isZero();
        assertThat(testCase.steps().isEmpty())
                .as("DRAFT 允许 0 步（先建个空壳记下来，回头补）")
                .isTrue();
    }

    @Test
    @DisplayName("创建：标题为空/超长被拒")
    void 创建时校验标题() {
        assertThatThrownBy(() -> TestCase.create(
                TENANT, PROJECT, TEST_PROJECT, null, new TestCaseCode("TC000001"),
                "   ", null, null, null, null, "tester", NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> TestCase.create(
                TENANT, PROJECT, TEST_PROJECT, null, new TestCaseCode("TC000001"),
                "x".repeat(257), null, null, null, null, "tester", NOW))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("流转：0 步的草稿不能提交生效（TEST_CASE_STEPS_REQUIRED）")
    void 零步不能生效() {
        TestCase testCase = newCase();
        assertThatThrownBy(() -> testCase.transitionTo(
                TestCaseStatus.ACTIVE, testCase.steps(), "tester", NOW))
                .as("「至少 1 步」是 ACTIVE 的门槛，不是创建的门槛")
                .isInstanceOf(NexoraException.class)
                .satisfies(ex -> assertThat(
                        (TestCaseErrorCode) ((NexoraException) ex).getErrorCode())
                        .isEqualTo(TestCaseErrorCode.TEST_CASE_STEPS_REQUIRED));
        assertThat(testCase.status())
                .as("校验失败时**不得**产生副作用——状态必须还是 DRAFT")
                .isEqualTo(TestCaseStatus.DRAFT);
    }

    @Test
    @DisplayName("流转：带 1 步后可以提交生效")
    void 有步骤可生效() {
        TestCase testCase = newCase();
        TestCaseStepList steps = TestCaseStepList.of(
                List.of(TestCaseStep.of(1, "输入错误密码", "wrong-pwd", "提示密码错误")));
        testCase.transitionTo(TestCaseStatus.ACTIVE, steps, "tester", NOW);
        assertThat(testCase.status()).isEqualTo(TestCaseStatus.ACTIVE);
        assertThat(testCase.steps().size())
                .as("流转时传入的步骤应被顺带落上（避免「先流转再替换步骤」的两次写）")
                .isEqualTo(1);
        assertThat(testCase.changeSet().containsField("status")).isTrue();
    }

    @Test
    @DisplayName("流转：非法边被拒，且状态不变")
    void 非法边被拒() {
        TestCase testCase = newCase();
        assertThatThrownBy(() -> testCase.transitionTo(
                TestCaseStatus.DEPRECATED, TestCaseStepList.empty(), "tester", NOW))
                .as("DRAFT → DEPRECATED 非法（D26）")
                .isInstanceOf(NexoraException.class);
        assertThat(testCase.status()).isEqualTo(TestCaseStatus.DRAFT);
    }

    @Test
    @DisplayName("归档后内容不可改（requireEditable）")
    void 归档后不可改() {
        TestCase testCase = newCase();
        testCase.transitionTo(TestCaseStatus.ARCHIVED, TestCaseStepList.empty(), "tester", NOW);
        assertThat(testCase.status()).isEqualTo(TestCaseStatus.ARCHIVED);
        assertThatThrownBy(() -> testCase.updateBasicInfo(
                new TestCaseEditor(Set.of(TestCaseEditor.FIELD_TITLE), "新标题",
                        null, null, null, null, null),
                "tester", NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(ex -> assertThat(
                        (TestCaseErrorCode) ((NexoraException) ex).getErrorCode())
                        .isEqualTo(TestCaseErrorCode.TEST_CASE_NOT_WRITABLE));
    }

    @Test
    @DisplayName("PATCH：字段缺失 → 不改；字段为 null → 清空（决策 D30 的同一形态）")
    void patch语义() {
        TestCase testCase = newCase();
        // 先填上描述。
        // ⚠️ 位置参数顺序：presentFields, title, description, precondition,
        //    expectedResult, priority, testSuiteId —— 7 个参数的位置很容易传错，
        //    而传错的表现是「字段被清空/未被设置」，不是编译错误
        testCase.updateBasicInfo(new TestCaseEditor(
                        Set.of(TestCaseEditor.FIELD_DESCRIPTION), null, "原描述",
                        null, null, null, null),
                "tester", NOW);
        assertThat(testCase.description()).isEqualTo("原描述");

        // ① 只改标题：描述**必须保持不变**
        testCase.updateBasicInfo(new TestCaseEditor(
                        Set.of(TestCaseEditor.FIELD_TITLE), "新标题",
                        null, null, null, null, null),
                "tester", NOW);
        assertThat(testCase.description())
                .as("字段缺失 → 不改。若实现成「null 即清空」，这里会变成 null")
                .isEqualTo("原描述");

        // ② 显式清空描述
        testCase.updateBasicInfo(new TestCaseEditor(
                        Set.of(TestCaseEditor.FIELD_DESCRIPTION), null,
                        null, null, null, null, null),
                "tester", NOW);
        assertThat(testCase.description())
                .as("字段被提供且值为 null → 清空")
                .isNull();
    }

    @Test
    @DisplayName("PATCH：值未变时不进变更集（决定发不发事件）")
    void 值未变不记变更() {
        TestCase testCase = newCase();
        testCase.updateBasicInfo(new TestCaseEditor(
                        Set.of(TestCaseEditor.FIELD_TITLE), "同一个标题",
                        null, null, null, null, null),
                "tester", NOW);
        testCase.clearChangeSet();

        // 用同样的值再改一次
        testCase.updateBasicInfo(new TestCaseEditor(
                        Set.of(TestCaseEditor.FIELD_TITLE), "同一个标题",
                        null, null, null, null, null),
                "tester", NOW);
        assertThat(testCase.changeSet().isEmpty())
                .as("值未变时变更集必须为空——调用方据此**不写库、不发事件**。"
                        + "否则「前端把整个表单 PATCH 一遍」会让每次保存都产生一个版本")
                .isTrue();
    }

    @Test
    @DisplayName("PATCH：标题不可清空（它是必填）")
    void 标题不可清空() {
        TestCase testCase = newCase();
        assertThatThrownBy(() -> testCase.updateBasicInfo(
                new TestCaseEditor(Set.of(TestCaseEditor.FIELD_TITLE), null,
                        null, null, null, null, null),
                "tester", NOW))
                .as("标题在库层是 NOT NULL，传 null 应报 TITLE_REQUIRED 而不是静默不改")
                .isInstanceOf(NexoraException.class)
                .satisfies(ex -> assertThat(
                        (TestCaseErrorCode) ((NexoraException) ex).getErrorCode())
                        .isEqualTo(TestCaseErrorCode.TEST_CASE_TITLE_REQUIRED));
    }

    @Test
    @DisplayName("replaceSteps：内容相同时返回 false 且不改动")
    void 步骤内容相同时不改() {
        TestCase testCase = newCase();
        TestCaseStepList steps = TestCaseStepList.of(
                List.of(TestCaseStep.of(1, "操作", null, "结果")));
        assertThat(testCase.replaceSteps(steps, "tester", NOW)).isTrue();
        testCase.clearChangeSet();
        assertThat(testCase.replaceSteps(steps, "tester", NOW))
                .as("内容完全相同时返回 false —— 调用方据此不发 TestCaseStepsReplacedEvent")
                .isFalse();
        assertThat(testCase.changeSet().isEmpty()).isTrue();
    }

    @Test
    @DisplayName("两个 version 的分工：advanceVersionNo 只动业务版本号")
    void 两个版本号分工() {
        TestCase testCase = newCase();
        assertThat(testCase.version()).isZero();
        assertThat(testCase.currentVersionNo()).isZero();

        int newVersionNo = testCase.advanceVersionNo("tester", NOW);
        assertThat(newVersionNo).isEqualTo(1);
        assertThat(testCase.currentVersionNo()).isEqualTo(1);
        assertThat(testCase.version())
                .as("乐观锁 version 由仓储在写库时 +1 —— advanceVersionNo **不得**动它。"
                        + "混在一起会让「业务版本」与「并发控制」互相污染")
                .isZero();
        assertThat(testCase.changeSet().containsField("versionNo")).isTrue();
    }

    @Test
    @DisplayName("onPersisted：乐观锁 +1 由仓储回写，不在业务方法里")
    void 持久化回写版本() {
        TestCase testCase = newCase();
        testCase.updateBasicInfo(new TestCaseEditor(
                        Set.of(TestCaseEditor.FIELD_TITLE), "新标题",
                        null, null, null, null, null),
                "tester", NOW);
        assertThat(testCase.version())
                .as("业务方法不得改 version —— 它们可能被调用多次而只写库一次")
                .isZero();
        testCase.onPersisted(1L);
        assertThat(testCase.version()).isEqualTo(1L);
    }

    @Test
    @DisplayName("关联需求：null 表示解除关联，且记为一次变更")
    void 关联需求() {
        TestCase testCase = newCase();
        testCase.linkRequirement(456L, "tester", NOW);
        assertThat(testCase.requirementId()).isEqualTo(456L);
        assertThat(testCase.changeSet().containsField("requirementId")).isTrue();

        testCase.clearChangeSet();
        testCase.linkRequirement(null, "tester", NOW);
        assertThat(testCase.requirementId())
                .as("传 null 表示解除关联（与「不改」区分开）")
                .isNull();
        assertThat(testCase.changeSet().containsField("requirementId")).isTrue();
    }

    @Test
    @DisplayName("关联需求：值相同时不改（幂等）")
    void 关联需求幂等() {
        TestCase testCase = newCase();
        testCase.linkRequirement(456L, "tester", NOW);
        testCase.clearChangeSet();
        testCase.linkRequirement(456L, "tester", NOW);
        assertThat(testCase.changeSet().isEmpty())
                .as("重复关联同一个需求不应产生变更记录与事件")
                .isTrue();
    }

    @Test
    @DisplayName("allowedActions 由状态机唯一决定（终态为空）")
    void 可用动作() {
        TestCase testCase = newCase();
        assertThat(testCase.allowedActions())
                .as("DRAFT 下可 activate / archive")
                .containsExactlyInAnyOrder("activate", "archive");
        testCase.transitionTo(TestCaseStatus.ARCHIVED, TestCaseStepList.empty(), "tester", NOW);
        assertThat(testCase.allowedActions())
                .as("终态没有任何可用动作")
                .isEmpty();
    }

    @Test
    @DisplayName("moveToSuite / recordTagChange / recordLinkChange 都记入变更集")
    void 其它变更都入集() {
        TestCase testCase = newCase();
        testCase.moveToSuite(101L, "tester", NOW);
        assertThat(testCase.testSuiteId()).isEqualTo(101L);
        assertThat(testCase.changeSet().containsField("testSuiteId")).isTrue();

        testCase.clearChangeSet();
        testCase.recordTagChange(1, 3, "tester", NOW);
        assertThat(testCase.changeSet().containsField("tagIds"))
                .as("标签变更要进变更集——TestCaseUpdatedEvent 的 changedFields 靠它")
                .isTrue();

        testCase.clearChangeSet();
        testCase.recordLinkChange(0, 2, "tester", NOW);
        assertThat(testCase.changeSet().containsField("linkIds")).isTrue();
    }

    /**
     * 构造一个新用例。
     *
     * @return 用例
     */
    private static TestCase newCase() {
        return TestCase.create(
                TENANT, PROJECT, TEST_PROJECT, null, new TestCaseCode("TC000001"),
                "登录失败三次后账号锁定", null, null, null, null, "tester", NOW);
    }
}
