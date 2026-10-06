package com.nexora.testcase.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 用例版本号值对象（<strong>用例内</strong>递增，从 1 开始）。
 *
 * <p>依据 {@code 02-domain-model.md} §7.1 与 §13。
 *
 * <p><strong>它与 {@link StepNo} 是同一形态</strong>（一个正整数包装），
 * 但<strong>刻意不合并成一个通用的 {@code PositiveInt}</strong>：
 * 「版本号」与「步骤序号」是两件事，合并后
 * {@code VersionNo(3)} 与 {@code StepNo(3)} 会互相赋值，而
 * <strong>编译器不会拦</strong>——那正是「同一形态不同语义」最容易出事的地方。
 *
 * <p><strong>取值范围与库层一致</strong>：{@code ck_test_case_version_no_positive}
 * 写的是 {@code version_no >= 1}。
 *
 * @param value 版本号，{@code >= 1}
 */
public record VersionNo(int value) {

    /**
     * 构造并校验。
     *
     * @param value 版本号
     * @throws NexoraException 小于 1
     */
    public VersionNo {
        if (value < 1) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "版本号必须从 1 开始：versionNo=" + value);
        }
    }

    /**
     * 由整数构造。
     *
     * @param value 版本号
     * @return 版本号
     */
    public static VersionNo of(int value) {
        return new VersionNo(value);
    }

    /**
     * 首个版本号（{@code 1}）。
     *
     * @return 版本号 1
     */
    public static VersionNo first() {
        return new VersionNo(1);
    }

    /**
     * 下一个版本号。
     *
     * <p><strong>唯一的递增入口</strong>——调用方不得写 {@code value + 1}
     * 再自行构造，否则「递增规则」会有两处实现。
     *
     * @return 当前值 + 1
     */
    public VersionNo next() {
        return new VersionNo(Math.addExact(value, 1));
    }

    @Override
    public String toString() {
        return String.valueOf(value);
    }
}
