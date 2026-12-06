package com.nexora.testcase.application;

import com.nexora.core.common.response.Degradation;
import com.nexora.testcase.application.query.TestCaseAttachmentView;
import com.nexora.testcase.application.query.TestCaseDetailView;
import com.nexora.testcase.application.query.TestCaseLinkView;
import com.nexora.testcase.application.query.TestCaseStepListView;
import com.nexora.testcase.application.query.TestCaseStepView;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseStatus;
import com.nexora.testcase.domain.model.TestCaseStep;
import com.nexora.testcase.domain.model.TestProject;
import com.nexora.testcase.domain.model.TestSuite;
import com.nexora.testcase.domain.repository.TestCaseAttachmentRepository;
import com.nexora.testcase.domain.repository.TestCaseLinkRepository;
import com.nexora.testcase.domain.repository.TestCaseTagRepository;
import com.nexora.testcase.domain.repository.TestProjectRepository;
import com.nexora.testcase.domain.repository.TestSuiteRepository;
import com.nexora.testcase.infrastructure.OrganizationFacadeAdapter;
import com.nexora.testcase.infrastructure.RequirementFacadeAdapter;
import com.nexora.testcase.infrastructure.SystemFacadeAdapter;
import com.nexora.testcase.infrastructure.TaskFacadeAdapter;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用例详情查询（{@code GET /api/v1/test-cases/{id}}）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.4。
 *
 * <p>⚠️ <strong>本服务是唯一返回用例正文的读路径</strong>
 * （描述 / 前置条件 / 预期结果 / 步骤内容）。它<strong>必须</strong>走
 * {@link TestCaseAccessGuard#requireVisibleTestCase}——
 * 这正是「正文只在详情接口出现」这条设计的原因：
 * 把正文放进列表项会让列表接口成为一条<strong>无校验的正文读取路径</strong>。
 *
 * <p><strong>★ {@code allowedActions} 的生成规则</strong>（契约 §4.4.1）：
 *
 * <table border="1">
 *   <caption>动作与条件</caption>
 *   <tr><th>动作</th><th>条件</th></tr>
 *   <tr><td>{@code update} / {@code replaceSteps} / {@code addAttachment} /
 *           {@code replaceTags} / {@code replaceLinks}</td><td>可写</td></tr>
 *   <tr><td>{@code activate}</td>
 *       <td>可写 <strong>且</strong> {@code status ∈ {DRAFT, DEPRECATED}}
 *           <strong>且</strong> {@code steps.total >= 1}</td></tr>
 *   <tr><td>{@code deprecate}</td><td>可写 <strong>且</strong> {@code status = ACTIVE}</td></tr>
 *   <tr><td>{@code archive}</td><td>可写 <strong>且</strong> {@code status ≠ ARCHIVED}</td></tr>
 *   <tr><td>{@code linkRequirement} / {@code linkTask}</td>
 *       <td>可写 <strong>且</strong> 对应关联为空</td></tr>
 *   <tr><td>{@code unlinkRequirement} / {@code unlinkTask}</td>
 *       <td>可写 <strong>且</strong> 对应关联非空</td></tr>
 *   <tr><td>{@code viewVersions}</td><td><strong>总是</strong></td></tr>
 * </table>
 *
 * <p>⚠️ <strong>{@code activate} 依赖 {@code steps.total}</strong>——
 * 这是 {@code allowedActions} 里唯一一个<strong>需要额外数据</strong>的动作。
 * 它<strong>必须算</strong>（{@code 02-domain-model.md} §2.4.1）：
 * 若不算，一条 0 步的草稿会拿到 {@code activate}，
 * 而用户点下去得到 409 —— <strong>界面给了后端不允许的操作</strong>。
 * 好在 {@code TestCase} 加载时<strong>已经装配了步骤</strong>（仓储的说明），
 * 因此这里不需要额外查询。
 *
 * <p>⚠️ <strong>{@code allowedActions} 不是权限判定</strong>（与 M07 / M08 逐字同）：
 * 它表达的是「<strong>当前状态下业务上允许什么</strong>」，<strong>不含</strong>
 * 「用户有没有权限点」。权限由 {@code @RequiresPermission} 拦，
 * <strong>两者都不能省</strong>：前端用 {@code allowedActions} 决定显示什么按钮，
 * 用权限点决定显示什么菜单。
 */
@Service("testCaseDetailQueryService")
public class TestCaseDetailQueryService {

    private final TestCaseAccessGuard guard;
    private final TestCaseTagRepository tagRepository;
    private final TestCaseLinkRepository linkRepository;
    private final TestCaseAttachmentRepository attachmentRepository;
    private final TestProjectRepository testProjectRepository;
    private final TestSuiteRepository testSuiteRepository;
    private final RequirementFacadeAdapter requirementAdapter;
    private final TaskFacadeAdapter taskAdapter;
    private final OrganizationFacadeAdapter organizationAdapter;
    private final SystemFacadeAdapter systemAdapter;

    /**
     * 构造服务。
     *
     * @param guard                访问守卫
     * @param tagRepository        标签仓储
     * @param linkRepository       外部链接仓储
     * @param attachmentRepository 附件仓储
     * @param testProjectRepository 测试项目仓储（解析名称）
     * @param testSuiteRepository  套件仓储（解析名称）
     * @param requirementAdapter   M07 适配器（需求标题）
     * @param taskAdapter          M08 适配器（任务标题）
     * @param organizationAdapter  M02 适配器（创建人 / 更新人姓名）
     * @param systemAdapter        M04 适配器（优先级标签）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public TestCaseDetailQueryService(
            TestCaseAccessGuard guard,
            TestCaseTagRepository tagRepository,
            TestCaseLinkRepository linkRepository,
            TestCaseAttachmentRepository attachmentRepository,
            TestProjectRepository testProjectRepository,
            TestSuiteRepository testSuiteRepository,
            RequirementFacadeAdapter requirementAdapter,
            TaskFacadeAdapter taskAdapter,
            OrganizationFacadeAdapter organizationAdapter,
            SystemFacadeAdapter systemAdapter) {
        this.guard = guard;
        this.tagRepository = tagRepository;
        this.linkRepository = linkRepository;
        this.attachmentRepository = attachmentRepository;
        this.testProjectRepository = testProjectRepository;
        this.testSuiteRepository = testSuiteRepository;
        this.requirementAdapter = requirementAdapter;
        this.taskAdapter = taskAdapter;
        this.organizationAdapter = organizationAdapter;
        this.systemAdapter = systemAdapter;
    }

    /**
     * 查用例详情。
     *
     * @param testCaseId 用例标识
     * @return 详情
     * @throws com.nexora.core.common.exception.NexoraException
     *         项目模块不可用（503）／用例不存在或不可见（404）
     */
    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * <p>详情视图里有三类跨模块解析出来的名字：
     * <ul>
     *   <li>{@code requirementTitle} ← M07（契约 §1.7 第 4 行）</li>
     *   <li>{@code taskTitle} ← M08（第 5 行）</li>
     *   <li>{@code createdByName} / {@code updatedByName} ← M02（第 1 行）</li>
     * </ul>
     *
     * <p>三者不可用时都降级为 {@code null}。缺了这一半，前端会把
     * 「依赖模块挂了」读成「这条用例本来就没关联需求 / 这个人没填名字」——
     * 用户会去核对一个本来正确的事实。
     *
     * <p>判定与文案的定义在适配器里（「同一规则只能有一个可信实现」），本方法只做转发。
     *
     * @return 降级记录
     */
    public List<Degradation> degradations() {
        return guard.degradations();
    }

    @Transactional(readOnly = true)
    public TestCaseDetailView detail(long testCaseId) {
        long tenantId = guard.tenantId();
        TestCase testCase = guard.requireVisibleTestCase(testCaseId);
        boolean governor = guard.governor();
        boolean writable = guard.isWritableQuietly(testCase);

        String testProjectName = testProjectRepository.findById(tenantId, testCase.testProjectId())
                .map(TestProject::name)
                .orElse(null);
        String suiteName = testCase.testSuiteId() == null ? null
                : testSuiteRepository.findById(tenantId, testCase.testSuiteId())
                        .map(TestSuite::name)
                        .orElse(null);
        String requirementTitle = requirementAdapter.findQuietly(tenantId, testCase.requirementId())
                .map(snapshot -> snapshot.title())
                .orElse(null);
        String taskTitle = taskAdapter.findQuietly(tenantId, testCase.taskId())
                .map(snapshot -> snapshot.title())
                .orElse(null);
        String priorityLabel = systemAdapter.priorityLabel(tenantId, testCase.priority())
                .orElse(null);

        return new TestCaseDetailView(
                testCase.id(),
                testCase.code().value(),
                testCase.projectId(),
                testCase.testProjectId(),
                testProjectName,
                testCase.testSuiteId(),
                suiteName,
                testCase.title(),
                testCase.description(),
                testCase.precondition(),
                testCase.expectedResult(),
                testCase.status().name(),
                testCase.priority(),
                priorityLabel,
                testCase.requirementId(),
                requirementTitle,
                testCase.taskId(),
                taskTitle,
                stepViews(testCase),
                tagRepository.findLabelIds(tenantId, testCase.id()),
                testCase.currentVersionNo(),
                testCase.version(),
                governor,
                allowedActions(testCase, writable),
                testCase.createdAt(),
                organizationAdapter.employeeNameOfOperator(tenantId, testCase.createdBy()),
                testCase.updatedAt(),
                organizationAdapter.employeeNameOfOperator(tenantId, testCase.updatedBy()),
                testCase.caseType(),
                testCase.automationStatus());
    }

    /**
     * 查用例的标签标识列表（走可见性校验）。
     *
     * <p><strong>为什么这三个查询在查询服务里而不是控制器里</strong>：
     * 控制器直接注入仓储会让「可见性校验」变成<strong>可选的</strong>——
     * 下一个新增的端点很容易忘记调它，而忘记的表现是
     * <strong>一条绕过可见性的读取路径</strong>，不报错。
     * 放在服务里让「校验 + 查询」成为一个不可分割的动作。
     * （M07 / M08 的控制器也都不直接依赖仓储。）
     *
     * @param testCaseId 用例标识
     * @return 标签标识列表
     */
    @Transactional(readOnly = true)
    public List<Long> tagIds(long testCaseId) {
        long tenantId = guard.tenantId();
        guard.requireVisibleTestCase(testCaseId);
        return tagRepository.findLabelIds(tenantId, testCaseId);
    }

    /**
     * 查用例的外部链接（走可见性校验）。
     *
     * @param testCaseId 用例标识
     * @return 链接列表（按 {@code sortOrder} 升序）
     */
    @Transactional(readOnly = true)
    public List<TestCaseLinkView> links(long testCaseId) {
        long tenantId = guard.tenantId();
        guard.requireVisibleTestCase(testCaseId);
        return linkRepository.listByTestCase(tenantId, testCaseId).stream()
                .map(link -> new TestCaseLinkView(
                        link.id(), link.title(), link.url(), link.sortOrder()))
                .toList();
    }

    /**
     * 查用例的附件（走可见性校验）。
     *
     * <p>⚠️ <strong>返回 {@code storageKey}</strong>（2026-10-31 O-47 统一三模块口径）：
     * 前端拿它去 {@code storageApi.downloadUrlByKey} 换临时地址；真正的防线在 M19。
     * 不解析 {@code createdBy} 的姓名——列表场景下多一次跨模块调用
     * 换一个「登记人」显示值不划算（详情页才需要）。
     *
     * @param testCaseId 用例标识
     * @return 附件列表（按创建时间升序）
     */
    @Transactional(readOnly = true)
    public List<TestCaseAttachmentView> attachments(long testCaseId) {
        long tenantId = guard.tenantId();
        guard.requireVisibleTestCase(testCaseId);
        return attachmentRepository.listByTestCase(tenantId, testCaseId).stream()
                .map(attachment -> new TestCaseAttachmentView(
                        attachment.id(),
                        attachment.fileName(),
                        attachment.fileSize(),
                        attachment.contentType(),
                        // ⚠️ O-47：三模块统一返回 storageKey —— 没有它前端换不到下载地址
                        attachment.storageKey(),
                        attachment.uploadStatus().name(),
                        attachment.createdAt(),
                        null))
                .toList();
    }

    /**
     * 按契约 §4.4.1 生成 {@code allowedActions}。
     *
     * <p>⚠️ <strong>本方法是该规则的唯一实现</strong>：把它放在这里而不是
     * 分散到 Web 层的 DTO 组装里，是因为「哪些按钮该亮」与
     * 「后端允许什么」必须来自同一处判断。
     *
     * @param testCase 用例（已装配步骤）
     * @param writable 当前是否可写
     * @return 动作名列表（顺序稳定，便于前端与测试断言）
     */
    private static List<String> allowedActions(TestCase testCase, boolean writable) {
        List<String> actions = new ArrayList<>();
        if (writable) {
            actions.add("update");
            actions.add("replaceSteps");
            actions.add("addAttachment");
            actions.add("replaceTags");
            actions.add("replaceLinks");
            TestCaseStatus status = testCase.status();
            // activate：目标状态要求步骤，因此必须看 steps.total
            if ((status == TestCaseStatus.DRAFT || status == TestCaseStatus.DEPRECATED)
                    && testCase.steps().satisfiesActivation()) {
                actions.add("activate");
            }
            if (status == TestCaseStatus.ACTIVE) {
                actions.add("deprecate");
            }
            if (!status.isTerminal()) {
                actions.add("archive");
            }
            actions.add(testCase.requirementId() == null
                    ? "linkRequirement" : "unlinkRequirement");
            actions.add(testCase.taskId() == null ? "linkTask" : "unlinkTask");
        }
        // 版本历史总是可看（只读，且与可写性无关）
        actions.add("viewVersions");
        return actions;
    }

    /**
     * 把步骤列表转成读模型。
     *
     * @param testCase 用例
     * @return 步骤列表视图（{@code total} 自动取列表长度）
     */
    private static TestCaseStepListView stepViews(TestCase testCase) {
        List<TestCaseStep> steps = testCase.steps().steps();
        List<TestCaseStepView> items = new ArrayList<>(steps.size());
        for (TestCaseStep step : steps) {
            items.add(new TestCaseStepView(
                    step.stepNo().value(),
                    step.action(),
                    step.testData(),
                    step.expectedResult()));
        }
        return TestCaseStepListView.of(items);
    }
}
