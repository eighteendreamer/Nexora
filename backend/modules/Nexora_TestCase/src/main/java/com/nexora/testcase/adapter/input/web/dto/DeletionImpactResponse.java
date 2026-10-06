package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.query.DeletionImpactView;

/**
 * 删除套件的影响预览响应
 * （{@code GET /api/v1/test-suites/{id}/deletion-impact}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.6——<strong>本模块新增的一个接口</strong>。
 *
 * <p>⚠️ <strong>若本接口失败，前端必须禁用确认按钮，不降级为「直接确认」</strong>
 * （{@code 01-module-design.md} §9）：删除套件会把其下用例退回「未分组」，
 * 且<strong>不可撤销</strong>。对照 M06/M07/M08 里那些「降级显示空列表 + 提示条」
 * 的场景，<strong>它们的后果是可恢复的</strong>（列表不全），而删除<strong>不可逆</strong>。
 *
 * @param testSuiteId       套件标识
 * @param suiteName         套件名
 * @param subtreeSuiteCount 会被一并删除的子套件数（不含自身）
 * @param caseCount         会被退回「未分组」的用例数（**含子树下的**）
 * @param attachmentCount   这些用例的附件总数
 */
public record DeletionImpactResponse(
        long testSuiteId,
        String suiteName,
        long subtreeSuiteCount,
        long caseCount,
        long attachmentCount) {

    /**
     * 由读模型构造。
     *
     * @param view 读模型
     * @return 响应
     */
    public static DeletionImpactResponse from(DeletionImpactView view) {
        return new DeletionImpactResponse(
                view.testSuiteId(),
                view.suiteName(),
                view.subtreeSuiteCount(),
                view.caseCount(),
                view.attachmentCount());
    }
}
