package com.nexora.testcase.domain.model;

/**
 * 单条用例在执行轮次中的执行结果。
 */
public enum TestRunItemResult {
    /** 待执行。 */
    PENDING,
    /** 通过。 */
    PASSED,
    /** 失败。 */
    FAILED,
    /** 阻塞。 */
    BLOCKED,
    /** 跳过。 */
    SKIPPED
}
