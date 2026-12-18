package com.nexora.testcase.api;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** 外部测试执行服务契约；主应用只允许通过此端口发起和取消执行。 */
public interface TestProvider {

    RunStart start(RunRequest request);

    RunStatus status(RunQuery request);

    void cancel(RunQuery request);

    record RunRequest(long tenantId, long testProjectId, long testRunId,
                     String environment, List<Long> testCaseIds) {
        public RunRequest {
            if (tenantId <= 0 || testProjectId <= 0 || testRunId <= 0
                    || testCaseIds == null || testCaseIds.isEmpty()) {
                throw new IllegalArgumentException("执行请求不合法");
            }
            testCaseIds = List.copyOf(testCaseIds);
        }
    }

    record RunQuery(long tenantId, long testProjectId, long testRunId,
                    String externalRunId) {
        public RunQuery {
            if (tenantId <= 0 || testProjectId <= 0 || testRunId <= 0
                    || externalRunId == null || externalRunId.isBlank()) {
                throw new IllegalArgumentException("执行查询请求不合法");
            }
            externalRunId = externalRunId.trim();
        }
    }

    record RunStart(String providerCode, String externalRunId, String status,
                    Instant startedAt) {
        public RunStart {
            Objects.requireNonNull(providerCode);
            Objects.requireNonNull(externalRunId);
            Objects.requireNonNull(status);
        }
    }

    record RunStatus(String providerCode, String externalRunId, String status,
                     Instant startedAt, Instant finishedAt, String failureReason) {
    }
}
