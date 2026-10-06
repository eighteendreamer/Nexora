package com.nexora.testcase.application;

import com.nexora.testcase.application.command.LinkRequirementCommand;
import com.nexora.testcase.application.command.LinkTaskCommand;
import com.nexora.testcase.domain.event.TestCaseLinkedEvent;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.service.TestCaseLinkPolicy;
import com.nexora.testcase.infrastructure.RequirementFacadeAdapter;
import com.nexora.testcase.infrastructure.TaskFacadeAdapter;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用例的跨模块关联（需求 / 任务）。
 *
 * <p>对应 {@code 04-api-contract.md} §8。<strong>本模块最重要的两个端点</strong>——
 * M09 是<strong>唯一反向写入 M07 / M08 关联</strong>的模块。
 *
 * <p><strong>★ 五步顺序不可调换</strong>（{@code 01-module-design.md} §4.5 决策 D5）：
 *
 * <pre>
 * ① 加载用例（带可见性 + 容器可写 + 角色）      → 各自的错误码
 * ② 校验乐观锁 version                        → 409 VERSION_CONFLICT
 * ③ 【跨模块】目标存在 + 同项目 + 可写          → 404 / 409 / 409
 * ④ 【副作用】更新列 + 变更记录 + 审计 + 事件
 * </pre>
 *
 * <p>⚠️ <strong>第 ③ 步的两个判定<u>不能</u>合并</strong>（{@code 02-domain-model.md} §9.1.2）：
 * <ul>
 *   <li><strong>可写</strong>：{@code isRequirementWritable} / {@code isTaskWritable}——
 *       它<strong>完全不看项目</strong></li>
 *   <li><strong>同项目</strong>：比较快照的 {@code projectId} 与用例的</li>
 * </ul>
 * 合并后，一条在<strong>别的项目</strong>里状态健康的 {@code ACTIVE} 需求
 * 会通过可写性检查，而用户看到的是「目标不可写」——<strong>真实原因是「跨项目」</strong>
 * （O-41 的形态：错误消息指向错误的字段）。
 *
 * <p><strong>两个判定的落点在 {@code *FacadeAdapter.requireLinkable}</strong>：
 * 那里是「先 {@code findById} 拿快照 → 发现跨项目立即拒绝（省一次跨模块调用）
 * → 同项目时仍调 {@code isXxxWritable}」的<strong>唯一实现</strong>。
 * 本服务<strong>不重复这两步</strong>——若在这里再判一遍，
 * 两个模块对「能不能关联」会有两套答案。
 *
 * <p>⚠️ <strong>{@code present} 的语义</strong>（决策 D30）：
 * {@code present = false} 表示请求体里没有该字段 → <strong>不改这一列</strong>；
 * {@code present = true} 且值为 {@code null} → <strong>清空</strong>（解除关联）。
 * 这与 M08 的「整体替换」（缺失即清空）<strong>不同</strong>——
 * M09 的关联是<strong>两个可空列</strong>，「我只想改任务关联，不想动需求关联」
 * 是常见诉求。
 */
@Service("testCaseLinkCommandService")
public class TestCaseLinkCommandService {

    private final TestCaseAccessGuard guard;
    private final TestCaseWriteSupport writeSupport;
    private final TestCaseLinkPolicy linkPolicy;
    private final RequirementFacadeAdapter requirementAdapter;
    private final TaskFacadeAdapter taskAdapter;

    /**
     * 构造服务。
     *
     * @param guard               访问守卫
     * @param writeSupport        写操作公共动作
     * @param linkPolicy          同项目校验策略（**不含**跨模块调用）
     * @param requirementAdapter  M07 适配器（存在性 + 同项目 + 可写性）
     * @param taskAdapter         M08 适配器（存在性 + 同项目 + 可写性）
     */
    public TestCaseLinkCommandService(
            TestCaseAccessGuard guard,
            TestCaseWriteSupport writeSupport,
            TestCaseLinkPolicy linkPolicy,
            RequirementFacadeAdapter requirementAdapter,
            TaskFacadeAdapter taskAdapter) {
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.linkPolicy = linkPolicy;
        this.requirementAdapter = requirementAdapter;
        this.taskAdapter = taskAdapter;
    }

    /**
     * 关联 / 解除关联需求（对应 {@code PUT /api/v1/test-cases/{id}/requirement}）。
     *
     * @param testCaseId 用例标识
     * @param command    命令
     * @throws com.nexora.core.common.exception.NexoraException
     *         不可见（404）／容器已归档或角色不足（403）／版本冲突（409）／
     *         目标不存在（404）／跨项目（409）／目标不可写（409）
     */
    @Transactional
    public void linkRequirement(long testCaseId, LinkRequirementCommand command) {
        if (!command.present()) {
            // 请求体里没有 requirementId → 不改这一列（**不是**解除关联）
            return;
        }
        long tenantId = guard.tenantId();
        TestCase testCase = guard.requireWritableTestCase(testCaseId).testCase();
        writeSupport.requireVersion(testCase, command.version());

        Long requirementId = command.requirementId();
        if (requirementId != null) {
            // 跨模块三步：存在性 → 同项目 → 可写性（**唯一实现**在适配器里）
            requirementAdapter.requireLinkable(tenantId, testCase.projectId(), requirementId);
        } else {
            // 解除关联不需要跨模块校验：目标已经不存在也无所谓
            // （这正是「清空」与「关联」在语义上的差别）
            requirementAdapter.requireAvailable();
        }
        testCase.linkRequirement(requirementId, guard.operator(), Instant.now());

        List<Object> events = new ArrayList<>(List.of(new TestCaseLinkedEvent(
                tenantId,
                testCase.id(),
                testCase.projectId(),
                TestCaseLinkedEvent.LINK_TYPE_REQUIREMENT,
                requirementId,
                Instant.now())));
        writeSupport.persist(testCase, command.version(), events);
        writeSupport.audit(testCaseId, "testcase.link.requirement", false,
                "asRole=" + guard.roleOf(testCase.projectId())
                        + "; requirementId=" + requirementId);
    }

    /**
     * 关联 / 解除关联任务（对应 {@code PUT /api/v1/test-cases/{id}/task}）。
     *
     * <p>与 {@link #linkRequirement} <strong>逐字同形</strong>，但两者刻意不合并：
     * 校验的 Facade 不同（{@code TaskQueryFacade} vs {@code RequirementQueryFacade}），
     * 且文案里的名词不同。合并后要传一个「名词」参数——
     * 那是把一个类型问题降级成字符串约定。
     *
     * @param testCaseId 用例标识
     * @param command    命令
     * @throws com.nexora.core.common.exception.NexoraException 同 {@link #linkRequirement}
     */
    @Transactional
    public void linkTask(long testCaseId, LinkTaskCommand command) {
        if (!command.present()) {
            return;
        }
        long tenantId = guard.tenantId();
        TestCase testCase = guard.requireWritableTestCase(testCaseId).testCase();
        writeSupport.requireVersion(testCase, command.version());

        Long taskId = command.taskId();
        if (taskId != null) {
            taskAdapter.requireLinkable(tenantId, testCase.projectId(), taskId);
        } else {
            taskAdapter.requireAvailable();
        }
        testCase.linkTask(taskId, guard.operator(), Instant.now());

        List<Object> events = new ArrayList<>(List.of(new TestCaseLinkedEvent(
                tenantId,
                testCase.id(),
                testCase.projectId(),
                TestCaseLinkedEvent.LINK_TYPE_TASK,
                taskId,
                Instant.now())));
        writeSupport.persist(testCase, command.version(), events);
        writeSupport.audit(testCaseId, "testcase.link.task", false,
                "asRole=" + guard.roleOf(testCase.projectId()) + "; taskId=" + taskId);
    }

    /**
     * 同项目校验（本地判定，供需要单独判断的调用方使用）。
     *
     * <p>⚠️ <strong>返回 {@code true} 只代表「项目相同」，不代表「可以关联」</strong>——
     * 调用方<strong>仍必须</strong>经适配器调 {@code isXxxWritable}
     * （{@code 02-domain-model.md} §9.1.2 的说明）。
     * 本方法的存在只是把「同项目」这条规则指向
     * {@link TestCaseLinkPolicy} 那一处实现。
     *
     * @param caseProjectId   用例的 {@code projectId}
     * @param targetProjectId 目标的 {@code projectId}
     * @return 相同返回 {@code true}
     */
    public boolean isSameProject(long caseProjectId, long targetProjectId) {
        return linkPolicy.isSameProject(caseProjectId, targetProjectId);
    }
}
