package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.query.TestCaseLinkView;

/**
 * 用例外部链接响应（{@code GET /api/v1/test-cases/{id}/links}）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.3。
 *
 * <p>⚠️ <strong>本响应的链接是「外部 URL」</strong>，<strong>不是</strong>
 * 需求 / 任务关联——那两项在详情响应里是 {@code requirementId} / {@code taskId}。
 *
 * @param id        链接标识
 * @param title     标题
 * @param url       链接（scheme 已归一化为小写）
 * @param sortOrder 排序值
 */
public record TestCaseLinkResponse(
        long id,
        String title,
        String url,
        int sortOrder) {

    /**
     * 由读模型构造。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TestCaseLinkResponse from(TestCaseLinkView view) {
        return new TestCaseLinkResponse(
                view.id(), view.title(), view.url(), view.sortOrder());
    }
}
