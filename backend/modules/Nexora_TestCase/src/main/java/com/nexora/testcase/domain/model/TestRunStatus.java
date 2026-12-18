package com.nexora.testcase.domain.model;

/**
 * 测试执行轮次状态。
 */
public enum TestRunStatus {
    /** 排队中。 */
    QUEUED,
    /** 运行中。 */
    RUNNING,
    /** 兼容人工记录的进行中状态。 */
    IN_PROGRESS,
    /** 已完成。 */
    COMPLETED,
    /** 执行失败。 */
    FAILED,
    /** 已取消。 */
    CANCELLED,
    /** 已超时。 */
    TIMED_OUT;

    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED || this == CANCELLED || this == TIMED_OUT;
    }

    public static TestRunStatus fromExternal(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("external status 不能为空");
        }
        return switch (value.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "QUEUED", "PENDING" -> QUEUED;
            case "RUNNING", "IN_PROGRESS" -> RUNNING;
            case "COMPLETED", "PASSED", "SUCCESS" -> COMPLETED;
            case "FAILED", "ERROR" -> FAILED;
            case "CANCELLED", "CANCELED" -> CANCELLED;
            case "TIMED_OUT", "TIMEOUT" -> TIMED_OUT;
            default -> throw new IllegalArgumentException("未知外部运行状态");
        };
    }
}
