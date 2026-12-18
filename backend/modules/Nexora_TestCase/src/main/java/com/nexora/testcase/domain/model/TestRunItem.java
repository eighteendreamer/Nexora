package com.nexora.testcase.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import java.time.Instant;
import java.util.Objects;

/**
 * 测试执行轮次中的单条用例执行明细（{@code project.test_run_item}）。
 */
public class TestRunItem {

    /** 实际结果备注上限。 */
    public static final int ACTUAL_RESULT_MAX = 2000;

    private Long id;
    private final long tenantId;
    private final long testRunId;
    private final long testCaseId;
    private final String caseCode;
    private final String caseTitle;
    private String externalItemId;
    private TestRunItemResult result;
    private String actualResult;
    private Long defectTaskId;
    private String executedBy;
    private Instant executedAt;
    private Instant updatedAt;

    /**
     * 创建初始待执行条目。
     *
     * @param tenantId   租户标识
     * @param testRunId  所属轮次标识
     * @param testCaseId 用例标识
     * @param caseCode   用例编码快照
     * @param caseTitle  用例标题快照
     * @param now        当前时刻
     */
    public TestRunItem(
            long tenantId,
            long testRunId,
            long testCaseId,
            String caseCode,
            String caseTitle,
            Instant now) {
        this.tenantId = tenantId;
        this.testRunId = testRunId;
        this.testCaseId = testCaseId;
        this.caseCode = Objects.requireNonNull(caseCode, "caseCode 不能为空");
        this.caseTitle = Objects.requireNonNull(caseTitle, "caseTitle 不能为空");
        this.result = TestRunItemResult.PENDING;
        this.updatedAt = Objects.requireNonNull(now, "now 不能为空");
    }

    /**
     * 从持久化状态还原。
     *
     * @param id           标识
     * @param tenantId     租户标识
     * @param testRunId    轮次标识
     * @param testCaseId   用例标识
     * @param caseCode     编码快照
     * @param caseTitle    标题快照
     * @param result       执行结果
     * @param actualResult 实际结果备注
     * @param defectTaskId 关联缺陷任务标识
     * @param executedBy   执行人
     * @param executedAt   执行时间
     * @param updatedAt    更新时间
     * @return 明细实体
     */
    public static TestRunItem restore(
            Long id, long tenantId, long testRunId, long testCaseId, String caseCode,
            String caseTitle, TestRunItemResult result, String actualResult,
            Long defectTaskId, String executedBy, Instant executedAt, Instant updatedAt) {
        return restore(id, tenantId, testRunId, testCaseId, caseCode, caseTitle, null,
                result, actualResult, defectTaskId, executedBy, executedAt, updatedAt);
    }

    @SuppressWarnings("checkstyle:ParameterNumber")
    public static TestRunItem restore(
            Long id, long tenantId, long testRunId, long testCaseId, String caseCode,
            String caseTitle, String externalItemId, TestRunItemResult result,
            String actualResult, Long defectTaskId, String executedBy, Instant executedAt,
            Instant updatedAt) {
        TestRunItem item = new TestRunItem(
                tenantId, testRunId, testCaseId, caseCode, caseTitle,
                updatedAt == null ? Instant.now() : updatedAt);
        item.id = id;
        item.externalItemId = externalItemId;
        item.result = Objects.requireNonNull(result, "result 不能为空");
        item.actualResult = actualResult;
        item.defectTaskId = defectTaskId;
        item.executedBy = executedBy;
        item.executedAt = executedAt;
        return item;
    }

    /**
     * 记录执行结果与关联缺陷。
     *
     * @param newResult       新结果（可为 {@code null} 表示不改结果，仅补充备注或缺陷）
     * @param newActualResult 实际结果（可为 {@code null} 表示不改）
     * @param clearActual     是否清空实际结果
     * @param newDefectTaskId 关联缺陷标识（可为 {@code null} 表示不改）
     * @param operator        执行人
     * @param now             当前时刻
     */
    public void record(
            TestRunItemResult newResult,
            String newActualResult,
            boolean clearActual,
            Long newDefectTaskId,
            String operator,
            Instant now) {
        Instant ts = Objects.requireNonNull(now, "now 不能为空");
        if (newResult != null) {
            this.result = newResult;
            this.executedBy = operator;
            this.executedAt = ts;
        }
        if (clearActual) {
            this.actualResult = null;
        } else if (newActualResult != null) {
            this.actualResult = normalizeActualResult(newActualResult);
        }
        if (newDefectTaskId != null) {
            if (newDefectTaskId <= 0) {
                throw new NexoraException(TestCaseErrorCode.TEST_CASE_LINK_TARGET_NOT_FOUND, "缺陷任务标识不合法");
            }
            this.defectTaskId = newDefectTaskId;
        }
        this.updatedAt = ts;
    }

    private static String normalizeActualResult(String raw) {
        if (raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > ACTUAL_RESULT_MAX) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_TEXT_TOO_LONG,
                    "实际结果不能超过 " + ACTUAL_RESULT_MAX + " 个字符");
        }
        return trimmed;
    }

    public Long id() {
        return id;
    }

    public long tenantId() {
        return tenantId;
    }

    public long testRunId() {
        return testRunId;
    }

    public long testCaseId() {
        return testCaseId;
    }

    public String caseCode() {
        return caseCode;
    }

    public String caseTitle() {
        return caseTitle;
    }

    public String externalItemId() {
        return externalItemId;
    }

    public void externalItemId(String value) {
        this.externalItemId = value;
    }

    public void recordExternal(String externalId, TestRunItemResult newResult, String newActualResult,
            Long newDefectTaskId, Instant now) {
        this.externalItemId = externalId == null || externalId.isBlank() ? null : externalId;
        this.result = Objects.requireNonNull(newResult, "result 不能为空");
        this.actualResult = newActualResult == null ? null : normalizeActualResult(newActualResult);
        this.defectTaskId = newDefectTaskId;
        this.executedAt = Objects.requireNonNull(now, "executedAt 不能为空");
        this.updatedAt = this.executedAt;
    }

    public TestRunItemResult result() {
        return result;
    }

    public String actualResult() {
        return actualResult;
    }

    public Long defectTaskId() {
        return defectTaskId;
    }

    public String executedBy() {
        return executedBy;
    }

    public Instant executedAt() {
        return executedAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }
}
