package com.nexora.testcase.application;

import java.time.Instant;
import java.util.List;

/** 外部执行回调应用命令。 */
public record TestRunWebhookRequest(String eventId, long tenantId, String externalRunId, String status,
        Instant startedAt, Instant finishedAt, String failureReason, List<Item> items) {
    public TestRunWebhookRequest {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /** 外部执行明细。 */
    public record Item(String externalItemId, long testCaseId, String result, String actualResult,
            Long defectTaskId) {
    }
}
