package com.nexora.requirement.application.query;

/**
 * 未完成子需求读模型。
 *
 * <p>它服务于 {@code 04-api-contract.md} §4.6 的「可操作错误信息」诉求：
 * 契约原本希望 {@code REQUIREMENT_CHILDREN_NOT_DONE} 的<strong>错误响应里带
 * {@code data}</strong>（「还有 3 个子需求未完成：REQ000043、…」并给出跳转链接）。
 *
 * <p><strong>2026-09-21 查证：该形状无法实现。</strong>Core 的
 * {@code Result.failure(NexoraError, String)} 把第 3 个构造参数（{@code data}）
 * 硬编码为 {@code null}，且没有带 {@code data} 的重载（缺口 O-16）。
 * 因此本模块按契约 §4.6 给出的<strong>建议改法</strong>落地：
 * 用一次独立的读接口 {@code GET /api/v1/requirements/{id}/unfinished-children}
 * 提供结构化列表，错误响应只给错误码 + 计数。
 *
 * <p>这样<strong>不动 Core、不滥用 {@code success} 语义</strong>，
 * 前端仍能拿到结构化列表并渲染跳转链接。
 *
 * @param id     子需求标识
 * @param code   子需求编码
 * @param title  子需求标题
 * @param status 子需求状态
 */
public record RequirementUnfinishedChildView(
        Long id,
        String code,
        String title,
        String status) {
}
