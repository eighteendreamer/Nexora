package com.nexora.testcase.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseStatus;
import com.nexora.testcase.domain.model.TestProject;
import com.nexora.testcase.domain.model.TestRun;
import com.nexora.testcase.domain.model.TestRunItem;
import com.nexora.testcase.domain.model.TestRunItemResult;
import com.nexora.testcase.domain.repository.TestCaseRepository;
import com.nexora.testcase.domain.repository.TestRunRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 测试执行轮次应用服务（创建轮次 / 列表 / 详情 / 记录执行结果与缺陷 / 完结轮次）。
 */
@Service("testRunService")
public class TestRunService {

    /** 单轮次最多包含用例数上限。 */
    private static final int MAX_CASES_PER_RUN = 200;

    private final TestCaseAccessGuard guard;
    private final TestRunRepository runRepository;
    private final TestCaseRepository testCaseRepository;
    private final TestCaseWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param guard              用例访问守卫
     * @param runRepository      执行轮次仓储
     * @param testCaseRepository 用例仓储
     * @param writeSupport       写支撑（审计）
     */
    public TestRunService(
            TestCaseAccessGuard guard,
            TestRunRepository runRepository,
            TestCaseRepository testCaseRepository,
            TestCaseWriteSupport writeSupport) {
        this.guard = guard;
        this.runRepository = runRepository;
        this.testCaseRepository = testCaseRepository;
        this.writeSupport = writeSupport;
    }

    /**
     * 创建执行轮次。
     *
     * @param testProjectId 测试项目标识
     * @param name          轮次名称
     * @param environment   测试环境，可为 {@code null}
     * @param testCaseIds   选中的用例标识列表；为空时自动纳入该测试项目下生效中的用例
     * @return 轮次详情
     */
    @Transactional
    public TestRunDetailView createRun(
            long testProjectId, String name, String environment, List<Long> testCaseIds) {
        long tenantId = guard.tenantId();
        TestProject testProject = guard.requireVisibleTestProjectForRead(testProjectId);
        guard.requireProjectCreatable(testProject.projectId());
        guard.requireWritableTestProject(testProjectId);

        List<TestCase> selectedCases = resolveCases(tenantId, testProject, testCaseIds);
        if (selectedCases.isEmpty()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_NOT_FOUND, "该测试项目下暂无可执行用例，请先创建或选择用例");
        }

        Instant now = Instant.now();
        String operator = guard.operator();
        TestRun savedRun = runRepository.insertRun(new TestRun(
                tenantId, testProject.projectId(), testProjectId, name, environment, operator, now));
        List<TestRunItem> items = new ArrayList<>(selectedCases.size());
        for (TestCase tc : selectedCases) {
            items.add(new TestRunItem(
                    tenantId, savedRun.id(), tc.id(), tc.code().value(), tc.title(), now));
        }
        List<TestRunItem> savedItems = runRepository.insertItems(items);
        writeSupport.auditResource(
                savedRun.id(),
                "testcase.run.create",
                false,
                "testProjectId=" + testProjectId + ", cases=" + savedItems.size());
        return new TestRunDetailView(toSummary(savedRun, savedItems), savedItems);
    }

    /**
     * 列出测试项目下的执行轮次（含各结果汇总计数）。
     *
     * @param testProjectId 测试项目标识
     * @return 轮次摘要列表
     */
    @Transactional(readOnly = true)
    public List<TestRunSummaryView> listRuns(long testProjectId) {
        long tenantId = guard.tenantId();
        guard.requireVisibleTestProjectForRead(testProjectId);
        List<TestRun> runs = runRepository.listByTestProject(tenantId, testProjectId);
        if (runs.isEmpty()) {
            return List.of();
        }
        List<Long> runIds = runs.stream().map(TestRun::id).toList();
        Map<Long, List<TestRunItem>> itemsByRun = runRepository.findItemsByRunIds(tenantId, runIds)
                .stream()
                .collect(Collectors.groupingBy(TestRunItem::testRunId));
        return runs.stream()
                .map(run -> toSummary(run, itemsByRun.getOrDefault(run.id(), List.of())))
                .toList();
    }

    /**
     * 查询执行轮次详情（含明细项）。
     *
     * @param runId 轮次标识
     * @return 详情
     */
    @Transactional(readOnly = true)
    public TestRunDetailView getRun(long runId) {
        long tenantId = guard.tenantId();
        TestRun run = requireVisibleRun(tenantId, runId);
        List<TestRunItem> items = runRepository.findItemsByRunId(tenantId, runId);
        return new TestRunDetailView(toSummary(run, items), items);
    }

    /**
     * 记录单条用例的执行结果 / 备注 / 关联缺陷。
     *
     * @param runId        轮次标识
     * @param itemId       明细标识
     * @param result       执行结果（可空，为空表示仅更新备注或缺陷关联）
     * @param actualResult 实际结果备注
     * @param clearActual  是否清空备注
     * @param defectTaskId 关联缺陷任务标识
     * @return 更新后的明细
     */
    @Transactional
    public TestRunItem recordItemResult(
            long runId,
            long itemId,
            TestRunItemResult result,
            String actualResult,
            boolean clearActual,
            Long defectTaskId) {
        long tenantId = guard.tenantId();
        TestRun run = requireWritableRun(tenantId, runId);
        if (run.isCompleted() && result != null) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_STATUS_TRANSITION_INVALID,
                    "该执行轮次已完结，不可修改执行结果");
        }
        TestRunItem item = runRepository.findItemById(tenantId, runId, itemId)
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_CASE_NOT_FOUND, "执行明细不存在：" + itemId));
        item.record(result, actualResult, clearActual, defectTaskId, guard.operator(), Instant.now());
        TestRunItem saved = runRepository.updateItem(item);
        writeSupport.auditResource(
                runId,
                "testcase.run.item.record",
                false,
                "itemId=" + itemId + ", result=" + saved.result()
                        + (saved.defectTaskId() == null ? "" : ", defectTaskId=" + saved.defectTaskId()));
        return saved;
    }

    /**
     * 完结执行轮次。
     *
     * @param runId 轮次标识
     * @return 完结后的详情
     */
    @Transactional
    public TestRunDetailView completeRun(long runId) {
        long tenantId = guard.tenantId();
        TestRun run = requireWritableRun(tenantId, runId);
        run.complete(Instant.now());
        TestRun saved = runRepository.updateRunWithVersion(run)
                .orElseThrow(writeSupport::concurrent);
        List<TestRunItem> items = runRepository.findItemsByRunId(tenantId, runId);
        writeSupport.auditResource(runId, "testcase.run.complete", false, "items=" + items.size());
        return new TestRunDetailView(toSummary(saved, items), items);
    }

    private List<TestCase> resolveCases(
            long tenantId, TestProject testProject, List<Long> requestedIds) {
        if (requestedIds != null && !requestedIds.isEmpty()) {
            Set<Long> uniqueIds = new LinkedHashSet<>(requestedIds);
            if (uniqueIds.size() > MAX_CASES_PER_RUN) {
                throw new NexoraException(
                        TestCaseErrorCode.TEST_CASE_PAGE_SIZE_INVALID,
                        "单次执行轮次最多包含 " + MAX_CASES_PER_RUN + " 条用例");
            }
            List<TestCase> found = testCaseRepository.findAllByIds(tenantId, uniqueIds);
            Map<Long, TestCase> byId = found.stream()
                    .filter(tc -> tc.testProjectId() == testProject.id())
                    .collect(Collectors.toMap(TestCase::id, tc -> tc));
            if (byId.size() != uniqueIds.size()) {
                throw new NexoraException(
                        TestCaseErrorCode.TEST_CASE_NOT_FOUND, "所选测试用例不存在或不属于当前测试项目");
            }
            List<TestCase> ordered = new ArrayList<>(uniqueIds.size());
            for (Long id : uniqueIds) {
                ordered.add(byId.get(id));
            }
            return ordered;
        }
        PageSlice<TestCase> slice = testCaseRepository.list(new TestCaseRepository.TestCaseQuery(
                tenantId,
                testProject.projectId(),
                testProject.id(),
                null,
                false,
                TestCaseStatus.ACTIVE,
                null,
                true,
                List.of(),
                1,
                100));
        if (!slice.items().isEmpty()) {
            return slice.items();
        }
        // 若尚未有 ACTIVE 用例，退而纳入测试项目下所有非归档用例，避免新建项目无法试用执行轮次
        PageSlice<TestCase> fallback = testCaseRepository.list(new TestCaseRepository.TestCaseQuery(
                tenantId,
                testProject.projectId(),
                testProject.id(),
                null,
                false,
                null,
                null,
                true,
                List.of(),
                1,
                100));
        return fallback.items().stream()
                .filter(tc -> tc.status() != TestCaseStatus.ARCHIVED)
                .toList();
    }

    private TestRun requireVisibleRun(long tenantId, long runId) {
        TestRun run = runRepository.findRunById(tenantId, runId)
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_CASE_NOT_FOUND, "测试执行轮次不存在或无权访问：" + runId));
        guard.requireVisibleTestProjectForRead(run.testProjectId());
        return run;
    }

    private TestRun requireWritableRun(long tenantId, long runId) {
        TestRun run = requireVisibleRun(tenantId, runId);
        guard.requireProjectCreatable(run.projectId());
        guard.requireWritableTestProject(run.testProjectId());
        return run;
    }

    private static TestRunSummaryView toSummary(TestRun run, List<TestRunItem> items) {
        int passed = 0;
        int failed = 0;
        int blocked = 0;
        int skipped = 0;
        int pending = 0;
        for (TestRunItem item : items) {
            switch (item.result()) {
                case PASSED -> passed++;
                case FAILED -> failed++;
                case BLOCKED -> blocked++;
                case SKIPPED -> skipped++;
                case PENDING -> pending++;
                default -> {
                    // unreachable
                }
            }
        }
        return new TestRunSummaryView(
                run, items.size(), passed, failed, blocked, skipped, pending);
    }

    /**
     * 轮次摘要读模型。
     *
     * @param run          轮次聚合
     * @param totalCount   用例总数
     * @param passedCount  通过数
     * @param failedCount  失败数
     * @param blockedCount 阻塞数
     * @param skippedCount 跳过数
     * @param pendingCount 待执行数
     */
    public record TestRunSummaryView(
            TestRun run,
            int totalCount,
            int passedCount,
            int failedCount,
            int blockedCount,
            int skippedCount,
            int pendingCount) {
    }

    /**
     * 轮次详情读模型。
     *
     * @param summary 摘要
     * @param items   明细项
     */
    public record TestRunDetailView(TestRunSummaryView summary, List<TestRunItem> items) {
    }
}
