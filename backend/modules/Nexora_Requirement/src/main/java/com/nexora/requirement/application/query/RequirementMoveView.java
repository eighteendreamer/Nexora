package com.nexora.requirement.application.query;

/**
 * 移动需求的结果读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §3.5。
 *
 * <p><strong>{@code affectedDescendants} 是本响应的存在理由</strong>：移动会
 * 连带改掉整棵子树的物化路径，前端需要提示「已同时移动 7 个子需求」——
 * 让批量副作用<strong>可见</strong>。没有这个字段时，用户只会看到「移动成功」，
 * 而库里已经有 7 行数据被改了。
 *
 * @param id                  需求标识
 * @param parentId            新父需求标识，可为 {@code null}
 * @param path                新物化路径
 * @param depth               新深度
 * @param affectedDescendants 被一并更新路径的后代数量
 * @param version             乐观锁版本（加载时的值；库层已 +1）
 */
public record RequirementMoveView(
        Long id,
        Long parentId,
        String path,
        int depth,
        int affectedDescendants,
        long version) {
}
