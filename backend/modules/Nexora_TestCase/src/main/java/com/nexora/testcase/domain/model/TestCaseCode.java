package com.nexora.testcase.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import java.util.regex.Pattern;

/**
 * 测试用例编码值对象。
 *
 * <p>格式：{@code TC} + 6~12 位数字，如 {@code TC000123}。
 * <strong>租户内唯一</strong>（库层 {@code uk_test_case_code}）。
 *
 * <p><strong>不带类型前缀</strong>（与 M08 的 {@code TaskCode} 同一判断）：
 * §19 的业务清单里<strong>没有「用例类型」这一项</strong>
 * （M08 的缺陷有 {@code BUG} 前缀是因为 §19 的缺陷是独立业务项）。
 * 若将来加上「用例类型」，编码前缀也不应跟着变——
 * 编码是<strong>标识</strong>，不是<strong>分类</strong>，改了前缀等于改了全部历史引用。
 *
 * <p><strong>{@code TC} 之后至少 6 位</strong>：{@code 000123}。
 * 超过 999999 时<strong>自然变 7 位</strong>（{@code 1000000}），
 * <strong>不截断、不跳号</strong>——位数上限 12 位（{@code varchar(16)} 容得下）。
 *
 * <p><strong>格式必须与库层 {@code ck_test_case_code_format} 逐字一致</strong>
 * （{@code ^TC[0-9]{6,12}$}）：{@code 09-test-plan.md} §3.5 会断言两者一致。
 * 两边不一致的后果是<strong>静默的</strong>——领域层放行但库层拒绝
 * （用户看到「保存失败」而不知道原因），或反之（脏数据进库）。
 *
 * @param value 编码文本，如 {@code TC000123}
 */
public record TestCaseCode(String value) {

    /**
     * 编码格式（<strong>必须与 V901 的 {@code ck_test_case_code_format} 逐字一致</strong>）。
     */
    private static final Pattern PATTERN = Pattern.compile("^TC[0-9]{6,12}$");

    /**
     * 构造并校验。
     *
     * @param value 编码文本
     * @throws NexoraException 为空或不匹配格式
     */
    public TestCaseCode {
        if (value == null || value.isBlank()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_CODE_INVALID, "用例编码不能为空");
        }
        if (!PATTERN.matcher(value).matches()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_CODE_INVALID,
                    "用例编码格式不合法：" + value + "（应为 TC + 6~12 位数字）");
        }
    }

    /**
     * 由序列号生成编码（<strong>零填充到 6 位</strong>）。
     *
     * @param seq 序列号，必须为正
     * @return 编码
     * @throws NexoraException 序列号非正
     */
    public static TestCaseCode of(long seq) {
        if (seq <= 0) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_CODE_INVALID, "用例序号必须为正数：" + seq);
        }
        // %06d：不足 6 位补零；超过 6 位保持原样（**不截断**）
        return new TestCaseCode("TC" + String.format("%06d", seq));
    }

    /**
     * 编码的格式模式（供测试断言「领域层与库层一致」）。
     *
     * @return 正则模式文本
     */
    public static String pattern() {
        return PATTERN.pattern();
    }

    @Override
    public String toString() {
        return value;
    }
}
