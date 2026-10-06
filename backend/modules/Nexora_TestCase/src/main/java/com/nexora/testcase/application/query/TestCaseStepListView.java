package com.nexora.testcase.application.query;

import java.util.List;

/**
 * 用例步骤列表（读模型）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.4 的 {@code steps} 对象。
 *
 * <p><strong>为什么包一层 {@code {items, total}} 而不是直接给数组</strong>
 * （与 M08 的嵌套集合同一形态）：{@code total} 让「被截断」成为
 * <strong>可观察的事实</strong>——只给数组时，前端无法区分
 * 「这条用例只有 20 步」与「有 200 步但只返回了前 20 步」。
 *
 * <p>⚠️ 字段名是 {@code items} 而<strong>不是</strong> {@code records}：
 * 嵌套集合用 {@code items}、普通分页列表用 {@code records}
 * （M08 的 D60 结论，两个名字<strong>并存</strong>，不是二选一）。
 *
 * @param items 步骤列表（按 {@code stepNo} 升序）
 * @param total 步骤总数（与 {@code items.size()} 相等——本接口不分页）
 */
public record TestCaseStepListView(
        List<TestCaseStepView> items,
        int total) {

    /**
     * 构造并归一化步骤列表。
     */
    public TestCaseStepListView {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * 由步骤列表构造。
     *
     * @param steps 步骤列表
     * @return 视图（{@code total} 自动取 {@code steps.size()}）
     */
    public static TestCaseStepListView of(List<TestCaseStepView> steps) {
        List<TestCaseStepView> normalized = steps == null ? List.of() : List.copyOf(steps);
        return new TestCaseStepListView(normalized, normalized.size());
    }
}
