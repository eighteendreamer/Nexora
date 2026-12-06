package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.model.TestRunItemResult;
import jakarta.validation.constraints.Size;
import java.util.Locale;

/**
 * 记录单条用例执行结果的请求体（{@code PATCH /api/v1/test-runs/{runId}/items/{itemId}}）。
 *
 * @param result            执行结果（{@code PENDING/PASSED/FAILED/BLOCKED/SKIPPED}），可为空表示不改状态
 * @param actualResult      实际结果备注，可为空表示不改
 * @param clearActualResult 是否清空实际结果备注
 * @param defectTaskId      关联缺陷任务标识，可为空表示不改
 */
public record RecordTestRunItemRequest(
        String result,

        @Size(max = 2000, message = "实际结果不能超过 2000 个字符")
        String actualResult,

        Boolean clearActualResult,
        Long defectTaskId) {

    /**
     * 解析执行结果枚举。
     *
     * @return 结果枚举；未传入时返回 {@code null}
     */
    public TestRunItemResult parsedResult() {
        if (result == null || result.isBlank()) {
            return null;
        }
        String normalized = result.trim().toUpperCase(Locale.ROOT);
        for (TestRunItemResult candidate : TestRunItemResult.values()) {
            if (candidate.name().equals(normalized)) {
                return candidate;
            }
        }
        throw new NexoraException(
                TestCaseErrorCode.TEST_CASE_STATUS_TRANSITION_INVALID,
                "非法的执行结果状态：" + result);
    }
}
