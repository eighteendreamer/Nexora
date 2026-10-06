package com.nexora.testcase.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link TestCaseStepList} 与 {@link TestCaseStep} 的单元测试。
 *
 * <p>覆盖 {@code 02-domain-model.md} §6.2 的三条约束：
 * <ol>
 *   <li>整组替换（由类型保证，不在这里测）</li>
 *   <li>至少 1 步（仅当 {@code ACTIVE} 时强制 → 见 {@code satisfiesActivation}）</li>
 *   <li>每步 {@code expectedResult} 必填</li>
 * </ol>
 *
 * <p><strong>为什么 {@code hasSameContent} 必须有独立用例</strong>
 * （{@code 06-event-contract.md} §5.1 的「内容不变不发事件」三落点之一）：
 * 漏掉它，「用户反复点保存」会<strong>在每次点击都发一个事件</strong>，
 * 而 M09 当前<strong>订阅方为 0</strong>——这个噪声要等到 M13 交付才暴露，
 * 届时排查已经很难定位到源头。
 */
class TestCaseStepListTest {

    @Test
    @DisplayName("构造器重排序号（忽略传入的 stepNo）")
    void 构造器重排() {
        // 故意传入错乱的序号——构造器应把它们重排成 1..n
        TestCaseStepList list = TestCaseStepList.of(List.of(
                step(5, "第三步", null, "结果三"),
                step(1, "第一步", null, "结果一"),
                step(9, "第二步", null, "结果二")));
        assertThat(list.steps()).extracting(s -> s.stepNo().value())
                .as("序号由构造器重排，且**按列表顺序**而不是按原序号")
                .containsExactly(1, 2, 3);
        assertThat(list.steps()).extracting(TestCaseStep::action)
                .containsExactly("第三步", "第一步", "第二步");
        assertThat(list.hasContiguousNos()).isTrue();
    }

    @Test
    @DisplayName("步数上限 200")
    void 步数上限() {
        List<TestCaseStep> steps = java.util.stream.IntStream.rangeClosed(1, 200)
                .mapToObj(i -> step(i, "步骤" + i, null, "结果" + i))
                .toList();
        assertThat(TestCaseStepList.of(steps).size()).isEqualTo(200);

        List<TestCaseStep> tooMany = java.util.stream.IntStream.rangeClosed(1, 201)
                .mapToObj(i -> step(i, "步骤" + i, null, "结果" + i))
                .toList();
        assertThatThrownBy(() -> TestCaseStepList.of(tooMany))
                .as("超过 200 步应被拒——超过 200 步的用例是用例拆分不当，不是技术问题")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("每步的 expectedResult 必填（§6.2 约束 3）")
    void 预期结果必填() {
        assertThatThrownBy(() -> step(1, "输入密码", null, null))
                .as("没有预期结果的「步骤」是操作说明，不是测试步骤")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> step(1, "输入密码", null, "   "))
                .as("全空白也算空")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("步骤的 action 必填")
    void 操作必填() {
        assertThatThrownBy(() -> step(1, "  ", null, "结果"))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("satisfiesActivation：空列表不满足（「至少 1 步」是 ACTIVE 的门槛）")
    void 空列表不满足生效前提() {
        assertThat(TestCaseStepList.empty().satisfiesActivation())
                .as("DRAFT 允许 0 步（先建个空壳记下来），因此这里必须返回 false 而不是抛错")
                .isFalse();
        assertThat(TestCaseStepList.of(List.of(step(1, "操作", null, "结果")))
                .satisfiesActivation())
                .isTrue();
    }

    @Test
    @DisplayName("hasSameContent：内容相同返回 true（决定发不发事件）")
    void 内容相同() {
        TestCaseStepList a = TestCaseStepList.of(List.of(
                step(1, "输入密码", "wrong-pwd", "提示错误"),
                step(2, "重复 3 次", null, "账号锁定")));
        TestCaseStepList b = TestCaseStepList.of(List.of(
                step(1, "输入密码", "wrong-pwd", "提示错误"),
                step(2, "重复 3 次", null, "账号锁定")));
        assertThat(a.hasSameContent(b))
                .as("内容完全相同时返回 true —— 调用方据此**不发** TestCaseStepsReplacedEvent")
                .isTrue();
    }

    @Test
    @DisplayName("hasSameContent：顺序不同算不同内容（列表有序）")
    void 顺序不同即不同() {
        TestCaseStepList a = TestCaseStepList.of(List.of(
                step(1, "登录", null, "进入首页"),
                step(2, "下单", null, "订单创建")));
        TestCaseStepList b = TestCaseStepList.of(List.of(
                step(1, "下单", null, "订单创建"),
                step(2, "登录", null, "进入首页")));
        assertThat(a.hasSameContent(b))
                .as("「先登录再下单」与「先下单再登录」不是同一件事——序号是位置，不是内容")
                .isFalse();
    }

    @Test
    @DisplayName("hasSameContent：任一步内容不同即不同")
    void 内容不同() {
        TestCaseStepList a = TestCaseStepList.of(List.of(step(1, "输入密码", null, "提示错误")));
        TestCaseStepList b = TestCaseStepList.of(List.of(step(1, "输入密码", null, "锁定账号")));
        assertThat(a.hasSameContent(b)).isFalse();
        assertThat(a.hasSameContent(null))
                .as("null 视为不同——避免调用方写出 NPE")
                .isFalse();
    }

    @Test
    @DisplayName("hasContiguousNos：序号恰好 1..n")
    void 序号连续性() {
        assertThat(TestCaseStepList.empty().hasContiguousNos()).isTrue();
        assertThat(TestCaseStepList.of(List.of(step(1, "a", null, "A")))
                .hasContiguousNos()).isTrue();
        // 构造器会重排，因此**构造出来的列表永远连续**——
        // 这正是「空洞」只能由**绕过领域层的直接写入**产生的原因
        assertThat(TestCaseStepList.of(List.of(
                step(1, "a", null, "A"), step(5, "b", null, "B")))
                .hasContiguousNos()).isTrue();
    }

    /**
     * 构造一个步骤（序号会被构造器重排，这里传什么都行）。
     *
     * @param no             原始序号
     * @param action         操作
     * @param testData       测试数据
     * @param expectedResult 预期结果
     * @return 步骤
     */
    private static TestCaseStep step(int no, String action, String testData,
                                     String expectedResult) {
        return TestCaseStep.of(no, action, testData, expectedResult);
    }
}
