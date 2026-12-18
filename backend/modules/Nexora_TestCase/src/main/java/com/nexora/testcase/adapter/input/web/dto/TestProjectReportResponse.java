package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.TestProjectReportQueryService;
import java.util.List;

/**
 * 测试项目执行报告响应。
 *
 * @param testProjectId 测试项目标识
 * @param runCount      执行轮次数
 * @param totalCount    全部轮次明细总数（重复执行按明细计数）
 * @param passedCount   通过明细数
 * @param failedCount   失败明细数
 * @param blockedCount  阻塞明细数
 * @param skippedCount  跳过明细数
 * @param pendingCount  待执行明细数
 * @param passRate      通过明细数除以全部明细数
 * @param latestRun     最新轮次摘要，无轮次时为空
 * @param runs          全部轮次摘要，按最新在前
 */
public record TestProjectReportResponse(
        long testProjectId,
        int runCount,
        int totalCount,
        int passedCount,
        int failedCount,
        int blockedCount,
        int skippedCount,
        int pendingCount,
        double passRate,
        TestRunSummaryResponse latestRun,
        List<TestRunSummaryResponse> runs) {

    /**
     * 从读模型转换。
     *
     * @param view 报告读模型
     * @return 响应
     */
    public static TestProjectReportResponse from(TestProjectReportQueryService.TestProjectReportView view) {
        return new TestProjectReportResponse(
                view.testProjectId(), view.runCount(), view.totalCount(), view.passedCount(),
                view.failedCount(), view.blockedCount(), view.skippedCount(), view.pendingCount(),
                view.passRate(), toResponse(view.latestRun()),
                view.runs().stream().map(TestProjectReportResponse::toResponse).toList());
    }

    private static TestRunSummaryResponse toResponse(
            TestProjectReportQueryService.TestRunSummaryView view) {
        if (view == null) {
            return null;
        }
        return new TestRunSummaryResponse(
                view.run().id(), view.run().projectId(), view.run().testProjectId(), view.run().name(),
                view.run().status().name(), view.run().environment(), view.totalCount(), view.passedCount(),
                view.failedCount(), view.blockedCount(), view.skippedCount(), view.pendingCount(),
                view.run().createdBy(), view.run().createdAt(), view.run().completedAt(), view.run().version());
    }
}
