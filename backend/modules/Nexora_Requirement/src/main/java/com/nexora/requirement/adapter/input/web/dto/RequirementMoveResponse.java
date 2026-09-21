package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.query.RequirementMoveView;

/**
 * 移动需求响应。
 *
 * <p>对应 {@code 04-api-contract.md} §3.5。
 *
 * <p><strong>{@code affectedDescendants} 必须回传</strong>：它是「被一并更新
 * {@code path} 的后代数量」，前端据此提示「已同时移动 7 个子需求」——
 * <strong>让批量副作用可见</strong>。不回传它，用户只会看到「移动成功」
 * 而库里已有若干行被改了。
 *
 * @param id                  需求标识
 * @param parentId            移动后的父需求标识，可为 {@code null}（已提升为根）
 * @param path                移动后的物化路径
 * @param depth               移动后的深度
 * @param affectedDescendants 被一并移动的后代数量
 * @param version             移动后的乐观锁版本
 */
public record RequirementMoveResponse(
        Long id,
        Long parentId,
        String path,
        int depth,
        int affectedDescendants,
        long version) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static RequirementMoveResponse from(RequirementMoveView view) {
        return new RequirementMoveResponse(
                view.id(),
                view.parentId(),
                view.path(),
                view.depth(),
                view.affectedDescendants(),
                view.version());
    }
}
