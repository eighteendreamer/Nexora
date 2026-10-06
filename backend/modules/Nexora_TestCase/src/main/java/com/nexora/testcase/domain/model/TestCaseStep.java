package com.nexora.testcase.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import java.util.List;

/**
 * 一个测试步骤（**用例的内嵌值对象，不是独立聚合**）。
 *
 * <p>依据 {@code 02-domain-model.md} §6。步骤没有独立生命周期——
 * 它们的<strong>整组替换</strong>（{@code PUT} 一次提交完整列表），
 * 因此不存在「单独改第 2 步」的操作。
 *
 * <p><strong>为什么步骤用独立表而不是 jsonb 数组</strong>
 * （{@code 08-reference-projects.md} §3.3，**注册为 P-REF-2**）：
 * 本模块有三条针对步骤的库层 CHECK，其中
 * {@code ck_test_case_step_expected_not_blank}（**每一步都要有预期结果**）
 * 是「步骤级 expectedResult」存在的意义所在。
 * jsonb 数组里「每个元素的某字段非空」在 SQL 里表达不了，
 * 只能退化成应用层校验——而 M09 的原则是「库层能表达的就该表达」。
 *
 * <p><strong>参考项目的做法与我们的选择不同</strong>：
 * QA Studio 的设计期步骤是 {@code TestCase.steps Json?} 字段
 * （一手核对：{@code prisma/schema.prisma}）。M09 仍选独立表，
 * 理由是上述库层约束——<strong>这个取舍已如实登记，不是疏漏</strong>。
 *
 * @param stepNo         步骤序号（**服务端生成**，见 {@link StepNo}）
 * @param action         操作描述，1–2000 字符，必填
 * @param testData       测试数据，可空，≤ 2000 字符
 * @param expectedResult 预期结果，1–2000 字符，<strong>必填</strong>
 */
public record TestCaseStep(
        StepNo stepNo,
        String action,
        String testData,
        String expectedResult) {

    /** 单步文本字段的上限（与库层 {@code varchar(2000)} 一致）。 */
    public static final int MAX_TEXT_LENGTH = 2000;

    /**
     * 构造并校验。
     *
     * @throws NexoraException 操作或预期结果为空 / 超过长度上限
     */
    public TestCaseStep {
        if (action == null || action.isBlank()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_STEP_ACTION_REQUIRED,
                    "步骤 " + (stepNo == null ? "?" : stepNo.value()) + " 的操作不能为空");
        }
        // 预期结果必填——这是「每步都能判断对错」的前提，也是本表 CHECK 的落点
        if (expectedResult == null || expectedResult.isBlank()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_STEP_EXPECTED_REQUIRED,
                    "步骤 " + stepNo.value() + " 的预期结果不能为空");
        }
        if (action.length() > MAX_TEXT_LENGTH
                || expectedResult.length() > MAX_TEXT_LENGTH
                || (testData != null && testData.length() > MAX_TEXT_LENGTH)) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_STEP_TOO_LONG,
                    "单步内容不能超过 " + MAX_TEXT_LENGTH + " 个字符");
        }
    }

    /**
     * 由下标与内容构造（**服务端重排序号的入口**）。
     *
     * @param index          数组下标（0-based）
     * @param action         操作描述
     * @param testData       测试数据，可空
     * @param expectedResult 预期结果
     * @return 步骤
     */
    public static TestCaseStep of(int index, String action, String testData, String expectedResult) {
        return new TestCaseStep(StepNo.fromIndex(index), action, testData, expectedResult);
    }

    /**
     * 重排为指定序号（整组替换时用）。
     *
     * @param newNo 新序号
     * @return 新序号的步骤（内容不变）
     */
    public TestCaseStep withNo(int newNo) {
        return new TestCaseStep(new StepNo(newNo), action, testData, expectedResult);
    }

    /**
     * 按数组顺序重排一组步骤的序号（<strong>唯一的重排实现</strong>）。
     *
     * <p>不变式 #8 的落点：无论调用方传来的 {@code stepNo} 是什么，
     * 返回的列表序号一定是 {@code 1, 2, ..., n}。
     *
     * @param steps 原始步骤列表（顺序即最终顺序）
     * @return 序号连续的新列表
     */
    public static List<TestCaseStep> renumber(List<TestCaseStep> steps) {
        if (steps == null) {
            return List.of();
        }
        return java.util.stream.IntStream.range(0, steps.size())
                .mapToObj(i -> steps.get(i).withNo(i + 1))
                .toList();
    }
}
