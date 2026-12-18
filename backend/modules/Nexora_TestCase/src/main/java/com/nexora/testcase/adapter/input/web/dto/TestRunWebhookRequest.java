package com.nexora.testcase.adapter.input.web.dto;

import java.time.Instant;
import java.util.List;

/** 外部测试执行服务回调载荷。 */
public record TestRunWebhookRequest(
        String eventId,
        long tenantId,
        String externalRunId,
        String status,
        Instant startedAt,
        Instant finishedAt,
        String failureReason,
        List<Item> items) {

    public TestRunWebhookRequest {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /** 外部执行明细结果。 */
    public record Item(
            String externalItemId,
            long testCaseId,
            String result,
            String actualResult,
            Long defectTaskId) {
    }
}
