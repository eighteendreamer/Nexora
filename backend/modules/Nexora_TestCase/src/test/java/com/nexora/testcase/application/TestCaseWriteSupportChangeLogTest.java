package com.nexora.testcase.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.testcase.domain.model.ChangeType;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseChangeLog;
import com.nexora.testcase.domain.model.TestCaseCode;
import com.nexora.testcase.domain.model.TestCaseStatus;
import com.nexora.testcase.domain.model.TestCaseStep;
import com.nexora.testcase.domain.model.TestCaseStepList;
import com.nexora.testcase.domain.model.TestCaseEditor;
import java.util.Set;
import com.nexora.testcase.domain.repository.TestCaseChangeLogRepository;
import com.nexora.testcase.domain.repository.TestCaseRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/**
 * {@link TestCaseWriteSupport#changeLogs} 的守卫测试（<strong>ChangeSet → 变更记录行</strong>）。
 *
 * <h2>⚠️⚠️ 为什么需要这个类（它守的是一个真实发生过的缺陷）</h2>
 * <p>{@code 2026-10-21} 的全链路冒烟发现：<strong>M09 除「创建」外的每一个写操作都返回 400</strong>
 * —— 状态流转、步骤整组替换、标签替换、关联需求 / 任务、改字段。
 * 报错是「变更分类 STATUS 不应携带字段名：fieldName=status」。
 *
 * <p><strong>根因</strong>：{@code TestCaseChangeLog.append} 的不变式是
 * 「只有 {@code UPDATED} 携带 {@code field_name}」，而本类的转换点把
 * {@code change.fieldName()} <u>无条件</u>传了进去。M07 的
 * {@code RequirementChangeLogRepositoryImpl} 与 M08 的 {@code TaskChangeLogRepositoryImpl}
 * 都有 {@code changeType.carriesFieldName() ? change.fieldName() : null} 这一句，
 * <strong>本模块是唯一漏掉的</strong>。
 *
 * <h2>⚠️ 为什么这个缺陷能活到「交付之后」</h2>
 * <p>因为它**只在「聚合 + 变更记录 + 落库」串起来时才出现**：
 * <ul>
 *   <li>聚合的单测（{@code TestCaseTest}）只断言 {@code changeSet()} 里的字段名 —— 那里是对的；</li>
 *   <li>{@code TestCaseChangeLog} 的单测只测「传进去什么就怎么校验」—— 那里也是对的；</li>
 *   <li>缺的是**中间那一步的契约**：谁负责把字段名摘掉。</li>
 * </ul>
 * → 因此本测试<strong>直接调转换点</strong>（而不是断言某个服务的方法），
 * 并且<strong>逐分类断言</strong>：这条规则的适用面是「所有非 {@code UPDATED} 的分类」，
 * 不是只有 {@code STATUS}。
 */
class TestCaseWriteSupportChangeLogTest {

    private static final long TENANT = 7L;
    private static final long PROJECT = 34L;
    private static final long TEST_PROJECT = 12L;
    private static final Instant NOW = Instant.parse("2026-10-21T02:00:00Z");

    private static TestCaseWriteSupport newSupport() {
        TestCaseAccessGuard guard = mock(TestCaseAccessGuard.class);
        when(guard.tenantId()).thenReturn(TENANT);
        when(guard.operator()).thenReturn("tester");
        return new TestCaseWriteSupport(
                guard,
                mock(TestCaseRepository.class),
                mock(TestCaseChangeLogRepository.class),
                mock(AuditEventPublisher.class),
                mock(ApplicationEventPublisher.class));
    }

    /**
     * 造一个<strong>已落库</strong>的用例。
     *
     * <p>⚠️ 必须用 {@code restore} 而不是 {@code create}：变更记录要写
     * {@code test_case_id}，而 {@code create} 出来的聚合 {@code id()} 是 {@code null}
     * （真实流程里它是「先 insert 再写变更记录」，所以有 id）。
     * 用 {@code create} 会让测试以 NPE 失败 —— 那是**测试造错了对象**，不是被测代码的问题。
     */
    private static TestCase persistedCase() {
        return TestCase.restore(
                901L, TENANT, PROJECT, TEST_PROJECT, null,
                new TestCaseCode("TC000001"), "登录后能看到工作台", null, null, null,
                TestCaseStatus.DRAFT, null, null, null, 0L, 0, TestCaseStepList.empty(),
                NOW, "tester", NOW, "tester");
    }

    @Test
    @DisplayName("⚠️ 状态流转 → 变更记录是 STATUS 且 field_name 为空（不是 400）")
    void 状态流转的变更记录不带字段名() {
        TestCase testCase = persistedCase();
        TestCaseStepList steps = TestCaseStepList.of(
                List.of(TestCaseStep.of(1, "打开首页", null, "看到工作台")));
        testCase.transitionTo(TestCaseStatus.ACTIVE, steps, "tester", NOW);

        List<TestCaseChangeLog> logs = newSupport().changeLogs(testCase);

        assertThat(logs)
                .as("ACTIVE 至少产生一条状态类变更记录（空变更集说明聚合没记）")
                .isNotEmpty();
        TestCaseChangeLog statusLog = logs.stream()
                .filter(log -> log.changeType() == ChangeType.STATUS)
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "没有 STATUS 变更记录：" + logs.stream().map(TestCaseChangeLog::changeType).toList()));
        assertThat(statusLog.fieldName())
                .as("STATUS 必须不带 field_name —— 带上就是 400，整条写路径不可用")
                .isNull();
        assertThat(statusLog.newValue()).isEqualTo(TestCaseStatus.ACTIVE.name());
    }

    @Test
    @DisplayName("⚠️ 关联需求 / 任务 → 变更记录是 LINK 且 field_name 为空")
    void 关联类的变更记录不带字段名() {
        TestCase testCase = persistedCase();
        testCase.linkRequirement(456L, "tester", NOW);

        List<TestCaseChangeLog> logs = newSupport().changeLogs(testCase);

        assertThat(logs).isNotEmpty();
        assertThat(logs)
                .allSatisfy(log -> {
                    assertThat(log.changeType())
                            .as("requirementId 必须映射到 LINK（ChangeType 的映射表）")
                            .isEqualTo(ChangeType.LINK);
                    assertThat(log.fieldName())
                            .as("LINK 必须不带 field_name")
                            .isNull();
                });
    }

    @Test
    @DisplayName("字段级变更仍是 UPDATED 且**保留**字段名（不能一刀切都置空）")
    void 字段级变更保留字段名() {
        TestCase testCase = persistedCase();
        testCase.updateBasicInfo(new TestCaseEditor(
                Set.of(TestCaseEditor.FIELD_TITLE), "登录后能看到新工作台",
                null, null, null, null, null), "tester", NOW);

        List<TestCaseChangeLog> logs = newSupport().changeLogs(testCase);

        assertThat(logs)
                .as("改标题必须产生 UPDATED 记录")
                .anySatisfy(log -> {
                    assertThat(log.changeType()).isEqualTo(ChangeType.UPDATED);
                    assertThat(log.fieldName()).isEqualTo("title");
                    assertThat(log.newValue()).isEqualTo("登录后能看到新工作台");
                });
        assertThat(logs)
                .as("UPDATED 是**唯一**允许带字段名的分类 —— 若这里也置空，历史页就失去字段级信息")
                .allSatisfy(log -> assertThat(log.fieldName()).isNotNull());
    }

    @Test
    @DisplayName("空变更集 → 不产生记录（决定发不发事件）")
    void 空变更集不产生记录() {
        TestCase testCase = persistedCase();
        assertThat(newSupport().changeLogs(testCase)).isEmpty();
    }
}
