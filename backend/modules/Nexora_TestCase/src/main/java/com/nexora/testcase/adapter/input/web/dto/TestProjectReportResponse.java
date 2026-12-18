package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.TestProjectReportQueryService;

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
        TestRunSummaryResponse latestRun) {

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
                view.passRate(), view.latestRun() == null
                        ? null : new TestRunSummaryResponse(
                                view.latestRun().run().id(), view.latestRun().run().projectId(),
                                view.latestRun().run().testProjectId(), view.latestRun().run().name(),
                                view.latestRun().run().status().name(), view.latestRun().run().environment(),
                                view.latestRun().totalCount(), view.latestRun().passedCount(),
                                view.latestRun().failedCount(), view.latestRun().blockedCount(),
                                view.latestRun().skippedCount(), view.latestRun().pendingCount(),
                                view.latestRun().run().createdBy(), view.latestRun().run().createdAt(),
                                view.latestRun().run().completedAt(), view.latestRun().run().version()));
    }
}
