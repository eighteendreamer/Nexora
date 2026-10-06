package com.nexora.testcase.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.testcase.application.command.TransitionCommand;
import com.nexora.testcase.application.query.TestCaseTransitionView;
import com.nexora.testcase.domain.event.TestCaseStatusChangedEvent;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseStatus;
import com.nexora.testcase.domain.service.TestCaseStatusPolicy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用例状态流转（{@code activate} / {@code deprecate} / {@code archive}）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.7。<strong>一动作一端点</strong>：
 * 目标状态由<strong>端点名</strong>决定，而不是由请求体里的一个 {@code status} 字段决定——
 * 这样「端点名即意图」，且权限点可以按端点区分
 * （{@code testcase:archive} 独立于 {@code testcase:status:change}）。
 *
 * <p><strong>★ 状态机只有一处实现</strong>：目标状态由
 * {@link TestCaseStatusPolicy#resolveTarget} 解析，
 * 合法性与前置条件由 {@link TestCase#transitionTo} 校验。
 * 本服务<strong>不写任何 {@code if (from == X && to == Y)}</strong>——
 * 那样会在「加一条合法边」时漏改其中几处，
 * 而漏掉的那一处表现为<strong>「某个不该能做的操作成功了」</strong>。
 *
 * <p><strong>「内容不变不发事件」在这里不适用</strong>：状态流转<strong>本身就是变化</strong>。
 * 库层状态机已保证「同状态流转」被拒绝，因此不存在「发了事件但其实没变」的情况。
 *
 * <p>⚠️ <strong>为什么 {@code activate} 要在这里查步骤</strong>
 * （{@code 02-domain-model.md} §3.4 第 ⑤ 步）：{@code DRAFT → ACTIVE} 的
 * 前置条件是「至少 1 个步骤且每步都有预期结果」。
 * {@link TestCase} 加载时<strong>已经装配了步骤</strong>
 * （{@code TestCaseRepositoryImpl} 的说明），因此这里不需要额外查询——
 * <strong>若仓储不装配步骤，这一步会静默地永远失败</strong>
 * （{@code canActivate()} 恒为 false）。
 */
@Service("testCaseTransitionService")
public class TestCaseTransitionService {

    /** 动作名：提交生效。 */
    public static final String ACTION_ACTIVATE = "activate";

    /** 动作名：标记过时。 */
    public static final String ACTION_DEPRECATE = "deprecate";

    /** 动作名：归档（**高危 + 二次确认**）。 */
    public static final String ACTION_ARCHIVE = "archive";

    private final TestCaseAccessGuard guard;
    private final TestCaseWriteSupport writeSupport;
    private final TestCaseStatusPolicy statusPolicy;

    /**
     * 构造服务。
     *
     * @param guard        访问守卫
     * @param writeSupport 写操作公共动作
     * @param statusPolicy 状态机（**唯一实现**）
     */
    public TestCaseTransitionService(
            TestCaseAccessGuard guard,
            TestCaseWriteSupport writeSupport,
            TestCaseStatusPolicy statusPolicy) {
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.statusPolicy = statusPolicy;
    }

    /**
     * 提交生效（{@code DRAFT → ACTIVE} / {@code DEPRECATED → ACTIVE}）。
     *
     * @param testCaseId 用例标识
     * @param command    命令（{@code confirmed} 被忽略）
     * @return 流转结果
     */
    @Transactional
    public TestCaseTransitionView activate(long testCaseId, TransitionCommand command) {
        return transition(testCaseId, command, ACTION_ACTIVATE);
    }

    /**
     * 标记过时（{@code ACTIVE → DEPRECATED}）。
     *
     * @param testCaseId 用例标识
     * @param command    命令（{@code confirmed} 被忽略）
     * @return 流转结果
     */
    @Transactional
    public TestCaseTransitionView deprecate(long testCaseId, TransitionCommand command) {
        return transition(testCaseId, command, ACTION_DEPRECATE);
    }

    /**
     * 归档（任意状态 → {@code ARCHIVED}，<strong>高危 + 二次确认</strong>）。
     *
     * <p>⚠️ <strong>这是唯一不可逆的状态流转</strong>（{@code 02-domain-model.md} §3.2
     * 的终态）。因此它单独一个权限点（{@code testcase:archive}），
     * 且必须二次确认。
     *
     * @param testCaseId 用例标识
     * @param command    命令（{@code confirmed} 必须为 {@code true}）
     * @return 流转结果
     */
    @Transactional
    public TestCaseTransitionView archive(long testCaseId, TransitionCommand command) {
        return transition(testCaseId, command, ACTION_ARCHIVE);
    }

    /**
     * 执行一次状态流转（三个端点共用的唯一实现）。
     *
     * <p><strong>顺序不可调换</strong>（{@code 05-permission-matrix.md} §6.2）：
     * ① 二次确认（高危动作）→ ② 可见性 + 容器可写 + 角色 → ③ 版本 →
     * ④ 状态机 + 前置条件 → ⑤ 落库 → ⑥ 审计 + 事件。
     *
     * <p><strong>① 为什么在最前</strong>：二次确认是「你有没有明确表示要做这件事」，
     * 与「你有没有权限」「这个对象存不存在」无关。放在后面会让未确认的请求
     * 也能通过可见性探测出「这个 id 存在」。
     *
     * @param testCaseId 用例标识
     * @param command    命令
     * @param action     动作名（{@code activate} / {@code deprecate} / {@code archive}）
     * @return 流转结果
     */
    private TestCaseTransitionView transition(
            long testCaseId, TransitionCommand command, String action) {
        boolean highRisk = ACTION_ARCHIVE.equals(action);
        if (highRisk) {
            // 高危动作必须先过二次确认（未确认 → 428），且这一步在可见性之前
            CommandSupport.requireConfirmed(command.confirmed(), "归档用例");
        }

        long tenantId = guard.tenantId();
        TestCase testCase = guard.requireWritableTestCase(testCaseId).testCase();
        writeSupport.requireVersion(testCase, command.version());

        // ⚠️ 流转前的状态必须在 transitionTo 之前捕获：
        //    transitionTo 会就地改 this.status，之后再读就已经是新状态了。
        //    （用「目标状态反推来源」在状态机新增分支时会得到错误的答案，
        //      而且不会有任何报错——事件载荷里的 fromStatus 会静静地错。）
        TestCaseStatus from = testCase.status();
        // 目标状态由状态机解析（**唯一实现**）；非法动作会在这里抛
        TestCaseStatus target = statusPolicy.resolveTarget(from, action);
        // 流转 + 前置条件（ACTIVE 需要至少 1 步且每步有预期结果）
        testCase.transitionTo(target, testCase.steps(), guard.operator(), Instant.now());

        List<Object> events = new ArrayList<>(List.of(new TestCaseStatusChangedEvent(
                tenantId,
                testCase.id(),
                testCase.projectId(),
                from.name(),
                target.name(),
                Instant.now())));
        writeSupport.persist(testCase, command.version(), events);
        writeSupport.audit(testCaseId, highRisk ? "testcase.archive" : "testcase.status.change",
                highRisk,
                "asRole=" + guard.roleOf(testCase.projectId()) + "; action=" + action);

        return new TestCaseTransitionView(
                testCase.id(),
                testCase.status().name(),
                testCase.version(),
                testCase.currentVersionNo(),
                List.copyOf(testCase.allowedActions()));
    }
}
