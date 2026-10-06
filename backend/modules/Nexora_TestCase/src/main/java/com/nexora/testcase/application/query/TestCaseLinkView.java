package com.nexora.testcase.application.query;

/**
 * 用例外部链接（读模型）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.3。
 *
 * <p>⚠️ <strong>本视图的链接是「外部 URL」</strong>，
 * <strong>不是</strong>需求 / 任务关联——那两项在详情视图里是
 * {@code requirementId} / {@code taskId} 两个字段。
 *
 * @param id        链接标识
 * @param title     标题
 * @param url       链接（scheme 已归一化为小写）
 * @param sortOrder 排序值
 */
public record TestCaseLinkView(
        long id,
        String title,
        String url,
        int sortOrder) {
}
