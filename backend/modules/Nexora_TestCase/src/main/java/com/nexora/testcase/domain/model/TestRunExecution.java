package com.nexora.testcase.domain.model;

import java.time.Instant;

/** 外部执行服务关联状态。 */
public record TestRunExecution(
        long tenantId,
        long testRunId,
        String providerCode,
        String externalRunId,
        String externalStatus,
        Instant startedAt,
        Instant finishedAt,
        Instant lastSyncedAt,
        String failureReason) {
}
