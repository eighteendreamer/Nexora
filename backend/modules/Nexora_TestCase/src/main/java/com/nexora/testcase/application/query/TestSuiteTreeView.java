package com.nexora.testcase.application.query;

import java.util.List;

/**
 * 套件树（读模型）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.4。
 *
 * <p><strong>为什么返回「树 + 未分组计数」两个部分</strong>：
 * 「未分组」不是一个真实套件（它没有 id、不能重命名、不能移动），
 * 因此<strong>不能</strong>伪装成树里的一个节点——那会让前端在点它时
 * 需要特判「这个节点其实不是套件」。
 *
 * @param testProjectId   测试项目标识
 * @param items           根节点列表（按 {@code sortOrder} 升序）
 * @param totalSuites     套件总数（含全部层级）
 * @param ungroupedCount  未分组用例数（{@code test_suite_id IS NULL}）
 */
public record TestSuiteTreeView(
        long testProjectId,
        List<TestSuiteTreeNodeView> items,
        int totalSuites,
        long ungroupedCount) {

    /**
     * 构造并归一化根节点列表。
     */
    public TestSuiteTreeView {
        items = items == null ? List.of() : List.copyOf(items);
    }
}
