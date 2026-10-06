package com.nexora.testcase.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import java.util.List;
import java.util.Objects;

/**
 * 测试步骤列表（<strong>有序集合值对象</strong>，封装「整组替换」的规则）。
 *
 * <p>把步骤列表做成值对象而不是让命令服务直接处理 {@code List<TestCaseStep>}，
 * 是为了让三条规则<strong>只有一处实现</strong>：
 * <ol>
 *   <li><strong>序号由服务端重排</strong>（{@link #reordered()}）：忽略客户端传入的 {@code stepNo}</li>
 *   <li><strong>步数上限</strong>（{@link #MAX_STEPS} = 200）：超限拒绝</li>
 *   <li><strong>内容等价判定</strong>（{@link #hasSameContent(TestCaseStepList)}）：
 *       决定 {@code TestCaseStepsReplacedEvent} <strong>发不发</strong></li>
 * </ol>
 *
 * <p>第 3 条是 {@code 06-event-contract.md} §5.1 的「内容不变不发事件」
 * 三个落点之一。它必须在这里实现且有测试覆盖，理由是：
 * 若漏掉，「用户反复点保存」会在<strong>每次点击都发一个事件</strong>，
 * 而 M09 当前<strong>订阅方为 0</strong>——这个噪声要等到 M13 交付才暴露，
 * 届时排查已经很难定位到源头（{@code 00-scope.md} §5 坑 #12 的同族）。
 *
 * @param steps 有序步骤列表（已重排序号）
 */
public record TestCaseStepList(List<TestCaseStep> steps) {

    /** 单个用例的步数上限（与 {@code 04-api-contract.md} §2.1 的
     * {@code TEST_CASE_STEPS_TOO_MANY} 一致）。 */
    public static final int MAX_STEPS = 200;

    /**
     * 归一化构造：{@code null} 视为空，做防御性拷贝，并重排序号。
     *
     * <p><strong>构造器里就重排序号</strong>，而不是提供一个
     * 「请记得调 renumber」的方法——后者是一个「调用方可能忘记」的约定，
     * 而序号连续是<strong>本值对象的不变式</strong>。
     *
     * @throws NexoraException 步骤数超过 {@link #MAX_STEPS}
     */
    public TestCaseStepList {
        List<TestCaseStep> normalized = steps == null ? List.of() : List.copyOf(steps);
        if (normalized.size() > MAX_STEPS) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_STEPS_TOO_MANY,
                    "单个用例的步骤不能超过 " + MAX_STEPS + " 步（当前 " + normalized.size() + " 步）");
        }
        steps = TestCaseStep.renumber(normalized);
    }

    /**
     * 空步骤列表。
     *
     * @return 不含任何步骤的列表
     */
    public static TestCaseStepList empty() {
        return new TestCaseStepList(List.of());
    }

    /**
     * 由原始步骤构造（序号会被重排）。
     *
     * @param steps 原始步骤
     * @return 步骤列表
     */
    public static TestCaseStepList of(List<TestCaseStep> steps) {
        return new TestCaseStepList(steps);
    }

    /**
     * 是否为空。
     *
     * @return 无步骤返回 {@code true}
     */
    public boolean isEmpty() {
        return steps.isEmpty();
    }

    /**
     * 步骤数。
     *
     * @return 步骤数
     */
    public int size() {
        return steps.size();
    }

    /**
     * 是否满足「可以生效」的前提：至少 1 步，且每步都有预期结果。
     *
     * <p>注意「每步都有预期结果」在 {@link TestCaseStep} 的构造器里已经强制，
     * 因此本方法实际只需判「非空」。<strong>但仍然显式再判一次</strong>，
     * 因为这里的语义是「满足流转前提」，而**不是**「数据碰巧合法」——
     * 若将来放宽 {@code TestCaseStep} 的校验（例如允许「待补充」的步骤），
     * 这个判定必须仍然正确，不能依赖另一个类的构造器副作用。
     *
     * @return 满足返回 {@code true}
     */
    public boolean satisfiesActivation() {
        if (steps.isEmpty()) {
            return false;
        }
        return steps.stream().allMatch(
                step -> step.expectedResult() != null && !step.expectedResult().isBlank());
    }

    /**
     * 内容是否与另一份相同（<strong>决定发不发事件</strong>）。
     *
     * <p>比较<strong>全部三列</strong>（{@code action} / {@code testData} /
     * {@code expectedResult}），<strong>不比较 {@code stepNo}</strong>——
     * 序号是位置而非内容，两组内容相同但顺序不同的步骤**是不同的内容**
     * （「先登录再下单」与「先下单再登录」不是同一件事）。
     *
     * <p>而顺序不同在 {@link #steps} 的列表相等性里已经体现（{@code List.equals} 有序），
     * 因此直接用 {@link List#equals(Object)} 即可——本方法只是给它一个
     * <strong>有名字的入口</strong>，避免调用方写成
     * {@code oldList.steps().equals(newList.steps())} 时漏掉「列表有序」这个事实。
     *
     * @param other 另一份步骤列表
     * @return 内容相同返回 {@code true}
     */
    public boolean hasSameContent(TestCaseStepList other) {
        if (other == null) {
            return false;
        }
        return steps.equals(other.steps);
    }

    /**
     * 序号连续性的自检（供巡检与测试使用）。
     *
     * <p>返回 {@code true} 表示序号恰好是 {@code 1..n}。
     * 库层的 {@code uk_test_case_step_no} <strong>防不了空洞</strong>
     * （{@code 1, 2, 5} 满足唯一性），因此这是唯一能发现空洞的检查。
     *
     * @return 连续返回 {@code true}
     */
    public boolean hasContiguousNos() {
        for (int i = 0; i < steps.size(); i++) {
            if (steps.get(i).stepNo().value() != i + 1) {
                return false;
            }
        }
        return true;
    }

    /**
     * 不可变视图。
     *
     * @return 步骤列表（不可变）
     */
    @Override
    public List<TestCaseStep> steps() {
        return steps;
    }

    /**
     * 相等性基于内容列表。
     *
     * @param other 比较对象
     * @return 内容相同返回 {@code true}
     */
    @Override
    public boolean equals(Object other) {
        return other instanceof TestCaseStepList that && Objects.equals(steps, that.steps);
    }

    /**
     * 与 {@link #equals(Object)} 一致。
     *
     * @return 哈希值
     */
    @Override
    public int hashCode() {
        return Objects.hash(steps);
    }
}
