package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.domain.model.TestRunItem;
import java.time.Instant;

/**
 * 测试执行轮次单条明细响应。
 *
 * @param id           明细标识
 * @param testRunId    轮次标识
 * @param testCaseId   用例标识
 * @param caseCode     用例编码快照
 * @param caseTitle    用例标题快照
 * @param result       执行结果
 * @param actualResult 实际结果备注
 * @param defectTaskId 关联缺陷任务标识
 * @param executedBy   执行人
 * @param executedAt   执行时间
 * @param updatedAt    更新时间
 */
public record TestRunItemResponse(
        long id,
        long testRunId,
        long testCaseId,
        String caseCode,
        String caseTitle,
        String externalItemId,
        String result,
        String actualResult,
        Long defectTaskId,
        String executedBy,
        Instant executedAt,
        Instant updatedAt) {

    /**
     * 从领域实体转换。
     *
     * @param item 明细
     * @return 响应
     */
    public static TestRunItemResponse from(TestRunItem item) {
        return new TestRunItemResponse(
                item.id(),
                item.testRunId(),
                item.testCaseId(),
                item.caseCode(),
                item.caseTitle(),
                item.externalItemId(),
                item.result().name(),
                item.actualResult(),
                item.defectTaskId(),
                item.executedBy(),
                item.executedAt(),
                item.updatedAt());
    }
}
