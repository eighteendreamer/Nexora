package com.nexora.testcase.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.testcase.domain.model.ChangeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link TestCaseVersionPolicy} 的单元测试（<strong>D4b「什么算关键变更」的守门用例</strong>）。
 *
 * <p>覆盖 {@code 01-module-design.md} §4.4 的 D4b 边界：
 *
 * <table border="1">
 *   <caption>触发与不触发</caption>
 *   <tr><th>字段</th><th>记版本</th></tr>
 *   <tr><td>{@code steps}</td><td>✅</td></tr>
 *   <tr><td>{@code precondition}</td><td>✅</td></tr>
 *   <tr><td>{@code expectedResult}</td><td>✅</td></tr>
 *   <tr><td>{@code title} / {@code description} / {@code priority} /
 *           {@code testSuiteId} / {@code tagIds} / {@code linkIds} /
 *           {@code requirementId} / {@code taskId} / {@code versionNo}</td>
 *       <td>❌</td></tr>
 * </table>
 *
 * <p><strong>为什么这条边界必须有测试</strong>（{@code 00-scope.md} §3.4）：
 * 不写死的话，「每次保存都生成一版」是<strong>最容易实现</strong>的做法，
 * <strong>而它会在一周内把表撑成热表</strong>。
 * 这条边界只写在文档里的话，某个新加的字段很容易被漏进「触发」一侧——
 * 而它的表现只是「版本数比预期多」，<strong>不报错</strong>。
 *
 * <p><strong>为什么它必须是纯函数</strong>：它只读 {@code ChangeSet}、不读聚合、
 * 不查库。因此可以用参数化单测穷尽，而不必每次起一个数据库。
 */
class TestCaseVersionPolicyTest {

    private final TestCaseVersionPolicy policy = new TestCaseVersionPolicy();

    /** 三个触发字段，逐个单测。 */
    @Test
    @DisplayName("步骤变更触发新版本")
    void 步骤触发() {
        ChangeSet changeSet = ChangeSet.empty().plus("steps", "3 步", "5 步");
        TestCaseVersionPolicy.VersionDecision decision = policy.decide(changeSet);
        assertThat(decision.required()).isTrue();
        assertThat(decision.summary())
                .as("摘要应含可读的步骤数变化")
                .contains("测试步骤").contains("3 步").contains("5 步");
    }

    @Test
    @DisplayName("用例级前置条件变更触发新版本")
    void 前置条件触发() {
        ChangeSet changeSet =
                ChangeSet.empty().plus("precondition", "<已填写>", "<已填写>");
        TestCaseVersionPolicy.VersionDecision decision = policy.decide(changeSet);
        assertThat(decision.required()).isTrue();
        assertThat(decision.summary()).contains("前置条件");
    }

    @Test
    @DisplayName("用例级预期结果变更触发新版本")
    void 预期结果触发() {
        ChangeSet changeSet =
                ChangeSet.empty().plus("expectedResult", "<已填写>", "<已填写>");
        TestCaseVersionPolicy.VersionDecision decision = policy.decide(changeSet);
        assertThat(decision.required()).isTrue();
        assertThat(decision.summary()).contains("预期结果");
    }

    @Test
    @DisplayName("元数据变更（标题/描述/优先级/套件/标签/链接/关联）都不触发新版本")
    void 元数据不触发() {
        // 逐条列出而不是「用一个数组循环」——后者在新增字段时会漏掉，
        // 而漏掉的表现正是「版本数比预期多」，不报错
        assertNotTriggering("title", "旧标题", "新标题");
        assertNotTriggering("description", "<已填写>", "<已填写>");
        assertNotTriggering("priority", "P1", "P0");
        assertNotTriggering("testSuiteId", "10", "20");
        assertNotTriggering("tagIds", "1 个", "3 个");
        assertNotTriggering("linkIds", "0 个", "2 个");
        assertNotTriggering("requirementId", null, "456");
        assertNotTriggering("taskId", "789", null);
        assertNotTriggering("versionNo", "1", "2");
    }

    @Test
    @DisplayName("空变更集不触发，且不带摘要")
    void 空变更不触发() {
        TestCaseVersionPolicy.VersionDecision decision = policy.decide(ChangeSet.empty());
        assertThat(decision.required()).isFalse();
        assertThat(decision.summary())
                .as("不记版本时不应有摘要——VersionDecision 的构造器会拒绝「不记版本却带摘要」")
                .isNull();
    }

    @Test
    @DisplayName("同时含触发字段与元数据字段时：触发，且摘要只含触发字段")
    void 混合变更() {
        ChangeSet changeSet = ChangeSet.empty()
                .plus("title", "旧", "新")
                .plus("steps", "3 步", "5 步")
                .plus("priority", "P1", "P0");
        TestCaseVersionPolicy.VersionDecision decision = policy.decide(changeSet);
        assertThat(decision.required()).isTrue();
        assertThat(decision.summary())
                .as("摘要只应描述触发版本的字段——把标题也算进去会让摘要误导读者")
                .contains("测试步骤")
                .doesNotContain("标题")
                .doesNotContain("优先级");
    }

    @Test
    @DisplayName("requiresNewVersion 是 decide 的布尔投影（两者必须一致）")
    void 布尔投影一致() {
        ChangeSet triggering = ChangeSet.empty().plus("steps", "1 步", "2 步");
        ChangeSet notTriggering = ChangeSet.empty().plus("title", "旧", "新");
        assertThat(policy.requiresNewVersion(triggering)).isTrue();
        assertThat(policy.requiresNewVersion(notTriggering)).isFalse();
        assertThat(policy.requiresNewVersion(null)).isFalse();
    }

    /**
     * 断言某个字段的变更<strong>不</strong>触发新版本。
     *
     * @param fieldName 字段名
     * @param oldValue  旧值
     * @param newValue  新值
     */
    private void assertNotTriggering(String fieldName, String oldValue, String newValue) {
        TestCaseVersionPolicy.VersionDecision decision =
                policy.decide(ChangeSet.empty().plus(fieldName, oldValue, newValue));
        assertThat(decision.required())
                .as("字段 %s 是元数据，不应触发新版本（D4b）", fieldName)
                .isFalse();
    }
}
