package com.nexora.testcase.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.application.command.CreateTestCaseCommand;
import com.nexora.testcase.application.command.ReplaceStepsCommand;
import com.nexora.testcase.application.command.UpdateTestCaseCommand;
import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.event.TestCaseCreatedEvent;
import com.nexora.testcase.domain.event.TestCaseStepsReplacedEvent;
import com.nexora.testcase.domain.event.TestCaseVersionCreatedEvent;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseCode;
import com.nexora.testcase.domain.model.TestCaseEditor;
import com.nexora.testcase.domain.model.TestCaseStep;
import com.nexora.testcase.domain.model.TestCaseStepList;
import com.nexora.testcase.domain.model.TestProject;
import com.nexora.testcase.domain.model.TestSuite;
import com.nexora.testcase.domain.repository.TestCaseRepository;
import com.nexora.testcase.domain.repository.TestCaseStepRepository;
import com.nexora.testcase.domain.repository.TestCaseVersionRepository;
import com.nexora.testcase.domain.repository.TestSuiteRepository;
import com.nexora.testcase.domain.service.TestCaseCodePolicy;
import com.nexora.testcase.domain.service.TestCaseVersionPolicy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用例写用例（创建 / 更新基本信息 / 整体替换步骤）。
 *
 * <p>它承载 {@code 04-api-contract.md} §4.1 / §4.5 / §4.6 三个端点。
 * 状态流转在 {@code TestCaseTransitionService}、关联在
 * {@code TestCaseLinkCommandService}、标签与附件各有自己的服务——
 * <strong>按「前置条件的形状」拆，而不是按「都改了 test_case 表」拆</strong>。
 *
 * <p><strong>★ 版本快照的触发点只有一处</strong>：{@link #update} 与
 * {@link #replaceSteps} 在写库之前调 {@link TestCaseVersionPolicy#decide}，
 * 由它回答「要不要记版本 + 一句摘要」。
 * 「什么算关键变更」这条规则<strong>只在策略里</strong>——
 * 若在这里再写一遍 {@code if (changeSet.containsField("steps"))}，
 * 两处会在「将来加一个关键字段」时分叉，而分叉的表现是
 * <strong>「某个字段改了但没产生版本」</strong>，不报错、难发现。
 */
@Service("testCaseCommandService")
public class TestCaseCommandService {

    private final TestCaseAccessGuard guard;
    private final TestCaseWriteSupport writeSupport;
    private final TestCaseRepository testCaseRepository;
    private final TestCaseStepRepository stepRepository;
    private final TestCaseVersionRepository versionRepository;
    private final TestSuiteRepository suiteRepository;
    private final TestCaseCodePolicy codePolicy;
    private final TestCaseVersionPolicy versionPolicy;

    /**
     * 构造服务。
     *
     * @param guard             访问守卫
     * @param writeSupport      写操作公共动作
     * @param testCaseRepository 用例仓储
     * @param stepRepository    步骤仓储（整组替换）
     * @param versionRepository 版本仓储（只追加）
     * @param suiteRepository   套件仓储（校验套件归属）
     * @param codePolicy        编码生成策略
     * @param versionPolicy     版本触发策略
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public TestCaseCommandService(
            TestCaseAccessGuard guard,
            TestCaseWriteSupport writeSupport,
            TestCaseRepository testCaseRepository,
            TestCaseStepRepository stepRepository,
            TestCaseVersionRepository versionRepository,
            TestSuiteRepository suiteRepository,
            TestCaseCodePolicy codePolicy,
            TestCaseVersionPolicy versionPolicy) {
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.testCaseRepository = testCaseRepository;
        this.stepRepository = stepRepository;
        this.versionRepository = versionRepository;
        this.suiteRepository = suiteRepository;
        this.codePolicy = codePolicy;
        this.versionPolicy = versionPolicy;
    }

    /**
     * 创建用例（对应 {@code POST /api/v1/test-projects/{id}/test-cases}）。
     *
     * <p>新用例恒为 {@code DRAFT}、{@code version = 0}、{@code currentVersionNo = 0}。
     * <strong>创建不产生版本快照</strong>——{@code currentVersionNo = 0} 表示
     * 「还没生成过任何版本」，第一个版本由第一次<strong>关键变更</strong>产生。
     *
     * <p><strong>步骤与用例在同一事务内写入</strong>：先插用例（拿 id），
     * 再整组替换步骤。两步分开会让「用例建好了但步骤没写进去」成为一个
     * <strong>可能的中间态</strong>，而它在界面上看起来完全正常（{@code DRAFT} 允许 0 步）。
     *
     * @param command 创建命令
     * @return 新用例的标识
     * @throws NexoraException 项目/测试项目不可写（403/404）／套件不属于该测试项目（400）／
     *                         标题非法（400）／步骤非法（400）
     */
    @Transactional
    public long create(CreateTestCaseCommand command) {
        long tenantId = guard.tenantId();
        // ⚠️ projectId **由测试项目推导**，不接受客户端传入：
        //    让客户端传会让「A 项目的用例挂到 B 项目的测试项目下」成为可能，
        //    而可见性、标签集合、项目角色全部按 projectId 判定
        TestProject testProject = guard.requireWritableTestProject(command.testProjectId());
        long projectId = testProject.projectId();
        guard.requireProjectCreatable(projectId);
        requireSuiteInTestProject(tenantId, command.testSuiteId(), command.testProjectId());

        TestCaseCode code = codePolicy.next(tenantId);
        TestCase testCase = TestCase.create(
                tenantId,
                projectId,
                command.testProjectId(),
                command.testSuiteId(),
                code,
                command.title(),
                command.description(),
                command.precondition(),
                command.expectedResult(),
                command.priority(),
                command.caseType(),
                command.automationStatus(),
                guard.operator(),
                Instant.now());

        TestCase saved = testCaseRepository.insert(testCase);
        TestCaseStepList steps = toStepList(command.steps());
        if (!steps.isEmpty()) {
            stepRepository.replaceAll(tenantId, saved.id(), steps);
        }

        writeSupport.audit(saved.id(), "testcase.create", false,
                "asRole=" + guard.roleOf(saved.projectId())
                        + "; testProjectId=" + saved.testProjectId());
        writeSupport.publish(List.of(new TestCaseCreatedEvent(
                tenantId,
                saved.id(),
                saved.projectId(),
                saved.testProjectId(),
                saved.testSuiteId(),
                saved.code().value(),
                Instant.now())));
        return saved.id();
    }

    /**
     * 更新用例基本信息（{@code PATCH} 语义）。
     *
     * <p>未提供的字段不修改；<strong>值未变时即使字段出现在请求体里也不触发版本</strong>
     * （契约 §4.6 第 2 条）——判据是 {@code ChangeSet} 是否非空。
     *
     * @param testCaseId 用例标识
     * @param command    更新命令
     * @throws NexoraException 不可见（404）／容器已归档或角色不足（403）／
     *                         版本冲突（409）／标题或文本非法（400）
     */
    @Transactional
    public void update(long testCaseId, UpdateTestCaseCommand command) {
        long tenantId = guard.tenantId();
        TestCase testCase = guard.requireWritableTestCase(testCaseId).testCase();
        writeSupport.requireVersion(testCase, command.version());

        TestCaseEditor editor = new TestCaseEditor(
                command.presentFields(),
                command.title(),
                command.description(),
                command.precondition(),
                command.expectedResult(),
                command.priority(),
                command.testSuiteId(),
                command.caseType(),
                command.automationStatus());
        testCase.updateBasicInfo(editor, guard.operator(), Instant.now());
        // testSuiteId 走独立方法：它不改内容，只改归属（不触发版本）
        if (editor.presents(TestCaseEditor.FIELD_TEST_SUITE_ID)) {
            requireSuiteInTestProject(tenantId, command.testSuiteId(), testCase.testProjectId());
            testCase.moveToSuite(command.testSuiteId(), guard.operator(), Instant.now());
        }

        List<Object> events = new ArrayList<>(writeSupport.updatedEvent(testCase));
        appendVersionIfRequired(tenantId, testCase, events);
        if (events.isEmpty() && testCase.changeSet().isEmpty()) {
            // 什么都没改：不写库、不发事件、不写变更记录（幂等）
            return;
        }
        writeSupport.persist(testCase, command.version(), events);
        writeSupport.audit(testCaseId, "testcase.update", false,
                "asRole=" + guard.roleOf(testCase.projectId())
                        + "; fields=" + String.join(",", command.presentFields()));
    }

    /**
     * 整体替换用例的步骤（对应 {@code PUT /api/v1/test-cases/{id}/steps}）。
     *
     * <p><strong>内容完全相同时什么都不做</strong>
     * （{@code 06-event-contract.md} §5.1 的「内容不变不发事件」三落点之一）：
     * 由 {@code TestCaseStepList.hasSameContent} 判定，
     * 而不是由「客户端提交了就不发」——后者会让「反复点保存」产生大量空事件。
     *
     * @param testCaseId 用例标识
     * @param command    替换命令
     * @throws NexoraException 不可见（404）／容器已归档或角色不足（403）／
     *                         版本冲突（409）／步骤非法（400）
     */
    @Transactional
    public void replaceSteps(long testCaseId, ReplaceStepsCommand command) {
        long tenantId = guard.tenantId();
        TestCase testCase = guard.requireWritableTestCase(testCaseId).testCase();
        writeSupport.requireVersion(testCase, command.version());

        TestCaseStepList steps = toStepList(command.steps());
        if (!testCase.replaceSteps(steps, guard.operator(), Instant.now())) {
            // 内容没变：不写库、不发事件、不写变更记录
            return;
        }
        stepRepository.replaceAll(tenantId, testCase.id(), steps);

        List<Object> events = new ArrayList<>(List.of(new TestCaseStepsReplacedEvent(
                tenantId, testCase.id(), testCase.projectId(), steps.size(), Instant.now())));
        appendVersionIfRequired(tenantId, testCase, events);
        writeSupport.persist(testCase, command.version(), events);
        writeSupport.audit(testCaseId, "testcase.steps.replace", false,
                "asRole=" + guard.roleOf(testCase.projectId()) + "; stepCount=" + steps.size());
    }

    /**
     * 若本次变更触发新版本，则推进业务版本号、追加版本快照并加一个事件。
     *
     * <p><strong>顺序</strong>：先由 {@link TestCaseVersionPolicy} 判定
     * （它只读 {@code ChangeSet}，不读聚合），再 {@code advanceVersionNo}，
     * 最后写版本表。版本号由聚合递增（{@code TestCase.advanceVersionNo}），
     * 而不是在这里 {@code currentVersionNo + 1} ——
     * 「业务版本号怎么算」只有一处实现。
     *
     * @param tenantId  租户标识
     * @param testCase  用例（携带本次变更集）
     * @param events    事件列表（本方法会往里追加）
     */
    private void appendVersionIfRequired(long tenantId, TestCase testCase, List<Object> events) {
        TestCaseVersionPolicy.VersionDecision decision = versionPolicy.decide(testCase.changeSet());
        if (!decision.required()) {
            return;
        }
        int newVersionNo = testCase.advanceVersionNo(guard.operator(), Instant.now());
        versionRepository.append(com.nexora.testcase.domain.model.TestCaseVersion.append(
                tenantId,
                testCase.id(),
                com.nexora.testcase.domain.model.VersionNo.of(newVersionNo),
                snapshotOf(testCase),
                decision.summary(),
                guard.operator(),
                Instant.now()));
        events.add(new TestCaseVersionCreatedEvent(
                tenantId, testCase.id(), testCase.projectId(), newVersionNo, Instant.now()));
    }

    /**
     * 构造用例的版本快照（<strong>JSON 对象</strong>）。
     *
     * <p>⚠️ <strong>快照的内容范围由 {@code 02-domain-model.md} §7.2 逐字规定</strong>：
     * 含 {@code code} / {@code title} / {@code description} / {@code precondition} /
     * {@code expectedResult} / {@code status} / {@code priority} / {@code steps} /
     * {@code requirementId} / {@code taskId} / {@code labelIds}；
     * <strong>不含</strong> {@code id} / {@code tenantId} / {@code projectId} /
     * {@code testProjectId} / <strong>{@code testSuiteId}</strong> / 乐观锁 {@code version} /
     * 审计时间 / 附件列表。
     *
     * <p>⚠️ <strong>{@code testSuiteId} 不进快照</strong>：它是「这条用例在哪个抽屉里」，
     * 而套件会被移动或删除——把它写进快照会让「还原一版」产生一个
     * <strong>指向错误套件的用例</strong>。
     *
     * <p>⚠️ <strong>{@code labelIds} 不在本方法里读</strong>：它是另一张表，
     * 而快照的写入点在命令服务的事务内。当前实现<strong>不写 {@code labelIds}</strong>
     * （标签变更不触发版本，因此「生成快照的那一刻」标签集合与上一次关键变更时
     * 可能不同——把它写进去会让快照里的标签与「那一版的内容」对不上）。
     * <strong>这一处取舍已如实登记</strong>。
     *
     * <p><strong>不引入 JSON 库</strong>：领域层手工拼装文本，
     * 因为快照的字段集合是<strong>固定的</strong>（§7.2 逐字规定），
     * 引入 Jackson 会把序列化细节带进领域层。库层的 {@code jsonb} 列会做真正的语法校验。
     *
     * @param testCase 用例
     * @return JSON 文本（对象）
     */
    private static String snapshotOf(TestCase testCase) {
        StringBuilder steps = new StringBuilder("[");
        List<TestCaseStep> stepList = testCase.steps().steps();
        for (int i = 0; i < stepList.size(); i++) {
            TestCaseStep step = stepList.get(i);
            if (i > 0) {
                steps.append(',');
            }
            steps.append("{\"stepNo\":").append(step.stepNo().value())
                    .append(",\"action\":").append(jsonString(step.action()))
                    .append(",\"testData\":").append(jsonString(step.testData()))
                    .append(",\"expectedResult\":").append(jsonString(step.expectedResult()))
                    .append('}');
        }
        steps.append(']');
        return new StringBuilder(512)
                .append("{\"code\":").append(jsonString(testCase.code().value()))
                .append(",\"title\":").append(jsonString(testCase.title()))
                .append(",\"description\":").append(jsonString(testCase.description()))
                .append(",\"precondition\":").append(jsonString(testCase.precondition()))
                .append(",\"expectedResult\":").append(jsonString(testCase.expectedResult()))
                .append(",\"status\":").append(jsonString(testCase.status().name()))
                .append(",\"priority\":").append(jsonString(testCase.priority()))
                .append(",\"steps\":").append(steps)
                .append(",\"requirementId\":").append(nullableNumber(testCase.requirementId()))
                .append(",\"taskId\":").append(nullableNumber(testCase.taskId()))
                .append('}')
                .toString();
    }

    /**
     * 把一个可空字符串转成 JSON 字面量（{@code null} → {@code null}）。
     *
     * <p>转义规则覆盖 JSON 规范要求的最小子集：
     * {@code "} / {@code \} / 控制字符。⚠️ <strong>不转义会让用例正文里的引号
     * 破坏整个快照的语法</strong>，而库层的 {@code jsonb} 会直接拒绝它——
     * 用户看到的是「快照格式不合法」（500），而真实原因是「描述里有个引号」。
     *
     * @param value 原始值，可为 {@code null}
     * @return JSON 字面量
     */
    private static String jsonString(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder out = new StringBuilder(value.length() + 16);
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }

    /**
     * 把一个可空标识转成 JSON 数字（{@code null} → {@code null}）。
     *
     * @param value 标识，可为 {@code null}
     * @return JSON 字面量
     */
    private static String nullableNumber(Long value) {
        return value == null ? "null" : value.toString();
    }

    /**
     * 把命令里的步骤输入转成领域值对象（<strong>序号由构造器重排</strong>）。
     *
     * @param inputs 步骤输入，可为 {@code null}
     * @return 步骤列表（入参为空时为空列表）
     */
    private static TestCaseStepList toStepList(List<CreateTestCaseCommand.StepInput> inputs) {
        if (inputs == null || inputs.isEmpty()) {
            return TestCaseStepList.empty();
        }
        List<TestCaseStep> steps = new ArrayList<>(inputs.size());
        for (CreateTestCaseCommand.StepInput input : inputs) {
            steps.add(TestCaseStep.of(
                    steps.size() + 1, input.action(), input.testData(), input.expectedResult()));
        }
        return TestCaseStepList.of(steps);
    }

    /**
     * 校验套件属于给定的测试项目（{@code null} 表示「未分组」，直接放行）。
     *
     * <p><strong>库层的复合外键会兜底</strong>（{@code fk_test_case_suite}），
     * 因此即使漏校验也不会产生脏数据——<strong>但报出来的是外键错误</strong>
     * 而不是可读的 400。本方法的作用是把「数据库约束违反」翻译成业务错误。
     *
     * @param tenantId      租户标识
     * @param suiteId       套件标识，可为 {@code null}
     * @param testProjectId 测试项目标识
     * @throws NexoraException 套件不存在或不属于该测试项目（400）
     */
    private void requireSuiteInTestProject(long tenantId, Long suiteId, long testProjectId) {
        if (suiteId == null) {
            return;
        }
        TestSuite suite = suiteRepository.findById(tenantId, suiteId)
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_SUITE_NOT_FOUND,
                        "套件不存在或无权访问：" + suiteId));
        if (suite.testProjectId() != testProjectId) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_SUITE_NOT_IN_SAME_PROJECT,
                    "套件必须与用例属于同一个测试项目：套件=" + suiteId
                            + "、其测试项目=" + suite.testProjectId()
                            + "、用例的测试项目=" + testProjectId);
        }
    }
}
