package com.nexora.testcase.domain.repository;

import com.nexora.testcase.domain.model.TestRunExecution;
import java.time.Instant;
import java.util.Optional;

/** 外部执行关联仓储。 */
public interface TestRunExecutionRepository {
    Optional<TestRunExecution> findByRun(long tenantId, long testRunId);
    Optional<TestRunExecution> findByExternal(long tenantId, String providerCode, String externalRunId);
    TestRunExecution save(TestRunExecution execution);
    boolean recordWebhookEvent(long tenantId, String eventId, Instant receivedAt);
}
