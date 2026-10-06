package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.query.TestSuiteTreeNodeView;
import com.nexora.testcase.application.query.TestSuiteTreeView;
import java.util.List;

/**
 * 套件树响应（{@code GET /api/v1/test-projects/{id}/test-suites/tree}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.4。
 *
 * <p>⚠️ <strong>「未分组」不是树里的一个节点</strong>：它没有 id、
 * 不能重命名、不能移动。把它伪装成节点会让前端在点它时需要特判
 * 「这个节点其实不是套件」。因此它单独一个 {@code ungroupedCount} 字段。
 *
 * @param testProjectId  测试项目标识
 * @param items          根节点列表
 * @param totalSuites    套件总数（含全部层级）
 * @param ungroupedCount 未分组用例数
 */
public record TestSuiteTreeResponse(
        long testProjectId,
        List<TestSuiteTreeNodeResponse> items,
        int totalSuites,
        long ungroupedCount) {

    /**
     * 由读模型构造。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TestSuiteTreeResponse from(TestSuiteTreeView view) {
        return new TestSuiteTreeResponse(
                view.testProjectId(),
                view.items().stream().map(TestSuiteTreeNodeResponse::from).toList(),
                view.totalSuites(),
                view.ungroupedCount());
    }

    /**
     * 套件树节点。
     *
     * @param id        套件标识
     * @param parentId  父套件，可为 {@code null}
     * @param name      名称
     * @param sortOrder 同级排序值
     * @param depth     深度（0-based）
     * @param caseCount 本节点**直接**挂的用例数
     * @param version   乐观锁版本（客户端写请求必须回传）
     * @param children  子节点（恒非 {@code null}）
     */
    public record TestSuiteTreeNodeResponse(
            long id,
            Long parentId,
            String name,
            int sortOrder,
            int depth,
            long caseCount,
            long version,
            List<TestSuiteTreeNodeResponse> children) {

        /**
         * 由读模型递归构造。
         *
         * @param view 读模型
         * @return 响应
         */
        public static TestSuiteTreeNodeResponse from(TestSuiteTreeNodeView view) {
            return new TestSuiteTreeNodeResponse(
                    view.id(),
                    view.parentId(),
                    view.name(),
                    view.sortOrder(),
                    view.depth(),
                    view.caseCount(),
                    view.version(),
                    view.children().stream().map(TestSuiteTreeNodeResponse::from).toList());
        }
    }
}
