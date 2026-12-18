package com.nexora.testcase.application;

import com.nexora.testcase.domain.model.TestRun;
import com.nexora.testcase.domain.model.TestRunItem;
import com.nexora.testcase.domain.repository.TestRunRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 测试项目执行报告查询服务。 */
@Service
public class TestProjectReportQueryService {

    private final TestCaseAccessGuard guard;
    private final TestRunRepository runRepository;

    /**
     * 构造报告查询服务。
     *
     * @param guard         用例访问守卫
     * @param runRepository 执行轮次仓储
     */
    public TestProjectReportQueryService(TestCaseAccessGuard guard, TestRunRepository runRepository) {
        this.guard = guard;
        this.runRepository = runRepository;
    }

    /**
     * 汇总测试项目下全部执行轮次明细；重复执行按明细重复计数。
     *
     * @param testProjectId 测试项目标识
     * @return 报告读模型
     */
    @Transactional(readOnly = true)
    public TestProjectReportView getReport(long testProjectId) {
        long tenantId = guard.tenantId();
        guard.requireVisibleTestProjectForRead(testProjectId);
        List<TestRun> runs = runRepository.listByTestProject(tenantId, testProjectId);
        List<Long> runIds = runs.stream().map(TestRun::id).toList();
        List<TestRunItem> items = runRepository.findItemsByRunIds(tenantId, runIds);
        int[] counts = countItems(items);
        double passRate = items.isEmpty() ? 0D : (double) counts[1] / items.size();
        List<TestRunSummaryView> runSummaries = runs.stream()
                .map(run -> new TestRunSummaryView(run, countItems(items.stream()
                        .filter(item -> item.testRunId() == run.id()).toList())))
                .toList();
        TestRunSummaryView latestRun = runSummaries.isEmpty() ? null : runSummaries.get(0);
        return new TestProjectReportView(testProjectId, runs.size(), items.size(), counts[1], counts[2],
                counts[3], counts[4], counts[5], passRate, latestRun, runSummaries);
    }

    private static int[] countItems(List<TestRunItem> items) {
        int[] counts = new int[6];
        counts[0] = items.size();
        for (TestRunItem item : items) {
            switch (item.result()) {
                case PENDING -> counts[5]++;
                case PASSED -> counts[1]++;
                case FAILED -> counts[2]++;
                case BLOCKED -> counts[3]++;
                case SKIPPED -> counts[4]++;
                default -> {
                    // unreachable
                }
            }
        }
        return counts;
    }

    /** 轮次摘要读模型。 */
    public record TestRunSummaryView(
            TestRun run, int totalCount, int passedCount, int failedCount,
            int blockedCount, int skippedCount, int pendingCount) {

        private TestRunSummaryView(TestRun run, int[] counts) {
            this(run, counts[0], counts[1], counts[2], counts[3], counts[4], counts[5]);
        }
    }

    /** 测试项目报告读模型。 */
    public record TestProjectReportView(
            long testProjectId, int runCount, int totalCount, int passedCount,
            int failedCount, int blockedCount, int skippedCount, int pendingCount,
            double passRate, TestRunSummaryView latestRun, List<TestRunSummaryView> runs) {
    }
}
