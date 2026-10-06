package com.nexora.testcase.domain.service;

import com.nexora.testcase.domain.TestCaseErrorCode;
import java.util.Objects;

/**
 * 套件层级移动校验的结果（<strong>不抛异常</strong>）。
 *
 * <p><strong>为什么用结果对象而不是异常</strong>（照抄 M07 的 {@code HierarchyCheckResult}）：
 * {@link TestSuiteHierarchyPolicy#checkMove} 有多种失败原因，而它们对应
 * <strong>不同的错误码</strong>（自父 400 / 环 409 / 深度 400 / 跨项目 400 / 同名 409），
 * 异常只能表达一个。用结果对象把「判定」与「翻译成错误码」分开：
 * 领域服务只回答「为什么不行」，应用层决定怎么呈现。
 *
 * @param ok        是否通过
 * @param errorCode 失败时的错误码；通过时为 {@code null}
 * @param message   失败原因（面向开发者与日志，不是给用户的最终文案）；通过时为 {@code null}
 * @param newDepth  通过时：移动后该套件的深度；失败时为 {@code -1}
 */
public record SuiteHierarchyCheckResult(
        boolean ok, TestCaseErrorCode errorCode, String message, int newDepth) {

    /**
     * 构造结果并保证形态一致（通过时无错误码，失败时有错误码）。
     *
     * @throws IllegalArgumentException 通过却带了错误码
     * @throws NullPointerException     失败却没带错误码
     */
    public SuiteHierarchyCheckResult {
        if (ok && (errorCode != null || message != null)) {
            throw new IllegalArgumentException("校验通过的结果不应携带错误码或失败原因");
        }
        if (!ok) {
            Objects.requireNonNull(errorCode, "校验失败的结果必须携带错误码");
        }
    }

    /**
     * 校验通过。
     *
     * @param newDepth 移动后的深度
     * @return 通过的结果
     */
    public static SuiteHierarchyCheckResult pass(int newDepth) {
        return new SuiteHierarchyCheckResult(true, null, null, newDepth);
    }

    /**
     * 校验失败。
     *
     * @param errorCode 错误码
     * @param message   失败原因
     * @return 失败的结果
     */
    public static SuiteHierarchyCheckResult fail(TestCaseErrorCode errorCode, String message) {
        return new SuiteHierarchyCheckResult(false, errorCode, message, -1);
    }
}
