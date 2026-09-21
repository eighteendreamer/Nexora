package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.query.RequirementUnfinishedChildView;

/**
 * 未完成子需求响应。
 *
 * <p>服务于 {@code GET /api/v1/requirements/{id}/unfinished-children}，
 * 它是 {@code 04-api-contract.md} §4.6 的<strong>建议改法</strong>：
 * {@code complete} 失败时错误响应本应带 {@code data.notDoneChildren}，
 * 但 Core 的 {@code Result.failure} 把 {@code data} 硬编码为 {@code null}
 * （缺口 O-16），因此「哪几个子需求没完成」改为一次独立的读接口。
 *
 * <p>前端拿到它之后可以直接渲染列表并给出跳转链接——这比
 * 「还有 3 个子需求未完成」的纯文本提示可操作得多。
 *
 * @param id     子需求标识
 * @param code   子需求编码
 * @param title  子需求标题
 * @param status 子需求当前状态
 */
public record RequirementUnfinishedChildResponse(Long id, String code, String title, String status) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static RequirementUnfinishedChildResponse from(RequirementUnfinishedChildView view) {
        return new RequirementUnfinishedChildResponse(
                view.id(), view.code(), view.title(), view.status());
    }
}
