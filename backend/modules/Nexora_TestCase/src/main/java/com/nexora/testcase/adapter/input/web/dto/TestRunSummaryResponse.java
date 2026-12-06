package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.TestRunService;
import com.nexora.testcase.domain.model.TestRun;
import java.time.Instant;

/**
 * 测试执行轮次摘要响应。
 *
 * @param id            轮次标识
 * @param projectId     所属 M06 项目标识
 * @param testProjectId 所属测试项目标识
 * @param name          名称
 * @param status        状态（{@code IN_PROGRESS} / {@code COMPLETED}）
 * @param environment   执行环境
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
 */
public record TestRunSummaryResponse(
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
        long version) {

    /**
     * 从读模型转换。
     *
     * @param view 摘要读模型
     * @return 响应
     */
    public static TestRunSummaryResponse from(TestRunService.TestRunSummaryView view) {
        TestRun run = view.run();
        return new TestRunSummaryResponse(
                run.id(),
                run.projectId(),
                run.testProjectId(),
                run.name(),
                run.status().name(),
                run.environment(),
                view.totalCount(),
                view.passedCount(),
                view.failedCount(),
                view.blockedCount(),
                view.skippedCount(),
                view.pendingCount(),
                run.createdBy(),
                run.createdAt(),
                run.completedAt(),
                run.version());
    }
}
