package com.nexora.project.adapter.input.web.dto;

import com.nexora.project.application.query.ProjectDocLinkView;

/**
 * 文档链接响应。
 *
 * <p>对应 {@code 04-api-contract.md} §2.3 与 §8。
 *
 * <p><strong>只有链接，没有内容</strong>（决策 D6）：M06 不抓取 URL 内容，
 * 因此响应里不会出现「标题」以外的远端数据。
 *
 * @param id        链接标识
 * @param title     标题
 * @param url       外部链接地址（协议限 http / https）
 * @param sortOrder 排序序号
 */
public record ProjectDocLinkResponse(Long id, String title, String url, int sortOrder) {

    /**
     * 由读模型构造响应。
     *
     * @param view 文档链接读模型
     * @return 响应
     */
    public static ProjectDocLinkResponse from(ProjectDocLinkView view) {
        return new ProjectDocLinkResponse(view.id(), view.title(), view.url(), view.sortOrder());
    }
}
