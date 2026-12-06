package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.TestRunService;
import java.time.Instant;
import java.util.List;

/**
 * 测试执行轮次详情响应（扁平摘要 + 明细列表）。
 *
 * @param id            轮次标识
 * @param projectId     所属 M06 项目标识
 * @param testProjectId 所属测试项目标识
 * @param name          名称
 * @param status        状态
 * @param environment   环境
 * @param totalCount    总用例数
 * @param passedCount   通过数
 * @param failedCount   失败数
 * @param blockedCount  阻塞数
 * @param skippedCount  跳过数
 * @param pendingCount  待执行数
 * @param createdBy     创建人
 * @param createdAt     创建时间
 * @param completedAt   完结时间
 * @param version       乐观锁版本
 * @param items         执行明细列表
 */
public record TestRunDetailResponse(
        long id,
        long projectId,
        long testProjectId,
        String name,
        String status,
        String environment,
        int totalCount,
        int passedCount,
        int failedCount,
        int blockedCount,
        int skippedCount,
        int pendingCount,
        String createdBy,
        Instant createdAt,
        Instant completedAt,
        long version,
        List<TestRunItemResponse> items) {

    /**
     * 从读模型转换。
     *
     * @param view 详情读模型
     * @return 响应
     */
    public static TestRunDetailResponse from(TestRunService.TestRunDetailView view) {
        TestRunSummaryResponse summary = TestRunSummaryResponse.from(view.summary());
        return new TestRunDetailResponse(
                summary.id(),
                summary.projectId(),
                summary.testProjectId(),
                summary.name(),
                summary.status(),
                summary.environment(),
                summary.totalCount(),
                summary.passedCount(),
                summary.failedCount(),
                summary.blockedCount(),
                summary.skippedCount(),
                summary.pendingCount(),
                summary.createdBy(),
                summary.createdAt(),
                summary.completedAt(),
                summary.version(),
                view.items().stream().map(TestRunItemResponse::from).toList());
    }
}
