package com.nexora.testcase.application;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.Degradation;
import com.nexora.project.api.VisibleProjects;
import com.nexora.testcase.application.query.TestCaseSummaryView;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseStatus;
import com.nexora.testcase.domain.model.TestProject;
import com.nexora.testcase.domain.model.TestSuite;
import com.nexora.testcase.domain.repository.TestCaseRepository;
import com.nexora.testcase.domain.repository.TestProjectRepository;
import com.nexora.testcase.domain.repository.TestSuiteRepository;
import com.nexora.testcase.infrastructure.SystemFacadeAdapter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用例列表查询（项目内视图 / 池视图）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.2 / §4.3 / §5.2。
 *
 * <p><strong>★ 可见性在 SQL 里完成</strong>（{@code 05-permission-matrix.md} §6.3）：
 * 「拿到 {@code visibleProjects} 后按 {@code project_id IN (...)} 过滤」。
 * 本服务只负责把守卫给出的
 * 「不受限 / 可见项目集合」翻译成 {@code TestCaseQuery} 的两个字段。
 * <strong>不</strong>「先查全量再在 Java 里过滤」——后者会让分页的
 * {@code total} 与条目数不一致、在两次调用之间产生「项目被转走」的窗口。
 *
 * <p>⚠️ <strong>{@code unrestricted} 与 {@code visibleProjectIds} 必须同时传</strong>：
 * 只传其一会让「不受限」被误读成「可见项目为空」，
 * 而后者的过滤方向是「什么都看不见」（fail-closed，不会越权，但会让治理者看不到数据）。
 *
 * <p><strong>降级方向指向更严</strong>：M06 不可用时
 * {@code ProjectFacadeAdapter.visibleProjects} 返回 {@code none()}，
 * 于是本服务拿到的可见项目集合为空 → 查询变成 {@code 1 = 0}（看得少）。
 * 这是刻意的：反方向会让「M06 抖动」升级为「任何租户成员都能看到全部用例」。
 */
@Service("testCaseQueryService")
public class TestCaseQueryService {

    private final TestCaseAccessGuard guard;
    private final TestCaseRepository testCaseRepository;
    private final TestProjectRepository testProjectRepository;
    private final TestSuiteRepository testSuiteRepository;
    private final SystemFacadeAdapter systemAdapter;

    /**
     * 构造服务。
     *
     * @param guard                访问守卫（租户 / 可见性 / 治理者的来源）
     * @param testCaseRepository   用例仓储
     * @param testProjectRepository 测试项目仓储（解析名称）
     * @param testSuiteRepository  套件仓储（解析名称）
     * @param systemAdapter        M04 适配器（优先级标签）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public TestCaseQueryService(
            TestCaseAccessGuard guard,
            TestCaseRepository testCaseRepository,
            TestProjectRepository testProjectRepository,
            TestSuiteRepository testSuiteRepository,
            SystemFacadeAdapter systemAdapter) {
        this.guard = guard;
        this.testCaseRepository = testCaseRepository;
        this.testProjectRepository = testProjectRepository;
        this.testSuiteRepository = testSuiteRepository;
        this.systemAdapter = systemAdapter;
    }

    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * <p>用例摘要里的 {@code priorityLabel} 来自 M04（契约 §1.7 的展示层缺数据），
     * 其余 {@code testProjectName} / {@code testSuiteName} 是**本模块自己的表**，
     * 不跨模块、不会降级。
     *
     * <p>⚠️ <strong>必须单独合并 {@code systemAdapter}</strong>：
     * {@link TestCaseAccessGuard#degradations()} 只汇总四个门面
     * （project / organization / requirement / task），
     * <strong>不含 M04</strong>——它不需要 M04 做任何判定。
     * 若这里只转发 guard，优先级标签降级时响应里不会有任何提示，
     * 用户看到的是「优先级显示成 {@code P1} 原始编码」却不知道为什么。
     *
     * @return 降级记录
     */
    public List<Degradation> degradations() {
        List<Degradation> all = new ArrayList<>(guard.degradations());
        all.addAll(systemAdapter.degradations());
        return List.copyOf(all);
    }

    /**
     * 项目内用例列表（{@code GET /api/v1/projects/{projectId}/testcases}）。
     *
     * <p>⚠️ <strong>项目不可见一律 404，不返回空列表</strong>：
     * 空列表会让前端把「这个项目不归你」读成「这个项目还没有用例」。
     *
     * @param projectId     项目标识
     * @param testProjectId 测试项目筛选，可空
     * @param testSuiteId   套件筛选，可空
     * @param status        状态筛选，可空
     * @param keyword       标题关键字，可空
     * @param page          页码，从 1 开始
     * @param pageSize      每页条数
     * @return 用例分页
     */
    @Transactional(readOnly = true)
    public PageSlice<TestCaseSummaryView> listByProject(
            long projectId, Long testProjectId, Long testSuiteId, TestCaseStatus status,
            String keyword, int page, int pageSize) {
        long tenantId = guard.tenantId();
        guard.requireProjectReadable(projectId);
        TestCasePaging.requirePage(page, pageSize, guard.pageSizeMax());
        TestCaseRepository.TestCaseQuery query = new TestCaseRepository.TestCaseQuery(
                tenantId,
                projectId,
                testProjectId,
                testSuiteId,
                false,
                status,
                keyword,
                guard.governor(),
                guard.visibleProjectIds(),
                page,
                pageSize);
        return toView(testCaseRepository.list(query));
    }

    /**
     * 池视图：跨项目的用例列表（{@code GET /api/v1/testcases}）。
     *
     * <p>⚠️ <strong>{@code projectId} 传 {@code null}</strong> 表示不限项目——
     * 这是本视图与项目内视图的<strong>唯一差别</strong>。
     * 可见性仍然生效（受限用户只会看到自己可见项目里的用例）。
     *
     * @param testProjectId 测试项目筛选，可空
     * @param testSuiteId   套件筛选，可空
     * @param status        状态筛选，可空
     * @param keyword       标题关键字，可空
     * @param page          页码，从 1 开始
     * @param pageSize      每页条数
     * @return 用例分页
     */
    @Transactional(readOnly = true)
    public PageSlice<TestCaseSummaryView> listPool(
            Long testProjectId, Long testSuiteId, TestCaseStatus status,
            String keyword, int page, int pageSize) {
        return listPool(testProjectId, testSuiteId, null, status, keyword, page, pageSize);
    }

    /**
     * 池视图：跨项目的用例列表（支持按关联需求筛选）。
     *
     * @param testProjectId 测试项目筛选，可空
     * @param testSuiteId   套件筛选，可空
     * @param requirementId 关联需求筛选，可空
     * @param status        状态筛选，可空
     * @param keyword       标题关键字，可空
     * @param page          页码，从 1 开始
     * @param pageSize      每页条数
     * @return 用例分页
     */
    @Transactional(readOnly = true)
    public PageSlice<TestCaseSummaryView> listPool(
            Long testProjectId, Long testSuiteId, Long requirementId, TestCaseStatus status,
            String keyword, int page, int pageSize) {
        long tenantId = guard.tenantId();
        TestCasePaging.requirePage(page, pageSize, guard.pageSizeMax());
        // ⚠️ 一次 M06 调用同时拿到 unrestricted / projectIds / truncated：
        //    用 listVisibleProjects() 而不是 governor() + visibleProjectIds() 两次调用，
        //    并在截断时记一条降级（否则池视图会静默只覆盖一部分项目）
        VisibleProjects visible = guard.listVisibleProjects();
        TestCaseRepository.TestCaseQuery query = new TestCaseRepository.TestCaseQuery(
                tenantId,
                null,
                testProjectId,
                testSuiteId,
                false,
                status,
                keyword,
                visible.unrestricted(),
                guard.projectIdsOf(visible),
                page,
                pageSize,
                requirementId);
        return toView(testCaseRepository.list(query));
    }

    /**
     * 某测试项目下的用例列表
     * （{@code GET /api/v1/test-projects/{id}/test-cases}）。
     *
     * @param testProjectId 测试项目标识
     * @param ungrouped     只看未分组（{@code test_suite_id IS NULL}）
     * @param testSuiteId   套件筛选，可空
     * @param status        状态筛选，可空
     * @param keyword       标题关键字，可空
     * @param page          页码，从 1 开始
     * @param pageSize      每页条数
     * @return 用例分页
     */
    @Transactional(readOnly = true)
    public PageSlice<TestCaseSummaryView> listByTestProject(
            long testProjectId, boolean ungrouped, Long testSuiteId, TestCaseStatus status,
            String keyword, int page, int pageSize) {
        long tenantId = guard.tenantId();
        TestProject testProject = guard.requireVisibleTestProjectForRead(testProjectId);
        TestCasePaging.requirePage(page, pageSize, guard.pageSizeMax());
        // ungrouped=true 时**强制** suiteId 为空（契约 §5.2：两者互斥）
        Long effectiveSuiteId = ungrouped ? null : testSuiteId;
        TestCaseRepository.TestCaseQuery query = new TestCaseRepository.TestCaseQuery(
                tenantId,
                testProject.projectId(),
                testProjectId,
                effectiveSuiteId,
                ungrouped,
                status,
                keyword,
                guard.governor(),
                guard.visibleProjectIds(),
                page,
                pageSize);
        // ⚠️ 「未分组」的过滤在 **SQL 里**（ungroupedOnly 标志），不是应用层后置过滤——
        //    后置过滤会让分页的 total 与条目数不一致（用户看到「共 50 条」但每页只显示 3 条）
        return toView(testCaseRepository.list(query));
    }

    /**
     * 把领域对象分页转成读模型分页（<strong>批量解析名称，避免 N+1</strong>）。
     *
     * @param slice 领域分页
     * @return 读模型分页
     */
    private PageSlice<TestCaseSummaryView> toView(PageSlice<TestCase> slice) {
        long tenantId = guard.tenantId();
        boolean governor = guard.governor();
        Map<String, String> priorityLabels = systemAdapter.priorityLabels(tenantId);
        Map<Long, String> projectNames = new HashMap<>();
        Map<Long, String> suiteNames = new HashMap<>();
        List<TestCaseSummaryView> items = slice.items().stream()
                .map(testCase -> new TestCaseSummaryView(
                        testCase.id(),
                        testCase.code().value(),
                        testCase.projectId(),
                        testCase.testProjectId(),
                        testProjectName(tenantId, testCase.testProjectId(), projectNames),
                        testCase.testSuiteId(),
                        suiteName(tenantId, testCase.testSuiteId(), suiteNames),
                        testCase.title(),
                        testCase.status().name(),
                        testCase.priority(),
                        testCase.priority() == null
                                ? null : priorityLabels.get(testCase.priority()),
                        testCase.requirementId(),
                        testCase.taskId(),
                        testCase.currentVersionNo(),
                        testCase.version(),
                        governor,
                        testCase.updatedAt(),
                        testCase.caseType(),
                        testCase.automationStatus()))
                .toList();
        return new PageSlice<>(items, slice.total(), slice.pageNumber(), slice.pageSize());
    }

    private String testProjectName(long tenantId, long testProjectId, Map<Long, String> cache) {
        return cache.computeIfAbsent(testProjectId, id -> testProjectRepository
                .findById(tenantId, id)
                .map(TestProject::name)
                .orElse(null));
    }

    private String suiteName(long tenantId, Long suiteId, Map<Long, String> cache) {
        if (suiteId == null) {
            return null;
        }
        return cache.computeIfAbsent(suiteId, id -> testSuiteRepository
                .findById(tenantId, id)
                .map(TestSuite::name)
                .orElse(null));
    }
}
