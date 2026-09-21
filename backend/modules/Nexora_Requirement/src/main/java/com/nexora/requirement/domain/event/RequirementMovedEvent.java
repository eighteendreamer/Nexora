package com.nexora.requirement.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 需求被移动事件（改父）。
 *
 * <p>预期订阅方：M08（同步任务的层级 / 迭代归属）、M20（搜索索引）。
 * <strong>当前无订阅方</strong>。
 *
 * <p><strong>这是唯一携带「影响面」的事件</strong>（{@code 06-event-contract.md} §3.2）：
 * 移动会在同一事务里<strong>批量更新所有后代的 {@code path}</strong>，
 * 因此本事件携带 {@code affectedDescendants}。
 *
 * <table border="1">
 *   <caption>为什么 {@code affectedDescendants} 必须进载荷</caption>
 *   <tr><th>若不携带</th><th>后果</th></tr>
 *   <tr><td>订阅方只知道「某条需求移动了」</td>
 *       <td>它无法判断「要不要刷新子树缓存」：要么<strong>全部刷新</strong>（浪费），
 *           要么<strong>不刷新</strong>（缓存陈旧）</td></tr>
 *   <tr><td><strong>携带它</strong></td>
 *       <td>订阅方据此决定：{@code > 0} → 刷新子树；{@code = 0} → 只刷新这一条</td></tr>
 * </table>
 *
 * <p><strong>{@code projectId} 可空</strong>：{@code DRAFT} 允许没有项目（决策 D18），
 * 而移动只要求需求<strong>不是只读状态</strong>（{@code DONE} / {@code CANCELLED}），
 * 草稿可以移动。订阅方必须处理 {@code null}，不能假定「移动了一定有项目」。
 *
 * <p><strong>两个父标识都可空，且含义不同</strong>：
 * {@code oldParentId == null} 表示「原先是根」，{@code newParentId == null}
 * 表示「提升为根」。两者<strong>不能</strong>用「是否为 null」推断「有没有移动」——
 * 移动一定有变化，但「根 → 根」不可能出现（{@code REQUIREMENT_HIERARCHY_SELF_PARENT}
 * 之外，同父移动也无意义，命令服务会拒绝）。
 *
 * @param tenantId            租户标识
 * @param requirementId       需求标识
 * @param projectId           所属项目标识，可为 {@code null}
 * @param oldParentId         原父标识，{@code null} 表示原先是根
 * @param newParentId         新父标识，{@code null} 表示提升为根
 * @param affectedDescendants 被一并更新 {@code path} 的后代数量
 * @param operatorId          操作人的账号标识
 * @param movedAt             移动时间
 */
public record RequirementMovedEvent(
        long tenantId,
        long requirementId,
        Long projectId,
        Long oldParentId,
        Long newParentId,
        int affectedDescendants,
        String operatorId,
        Instant movedAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 操作人 / 移动时间为空
     * @throws IllegalArgumentException 新旧父相同，或影响面为负数
     */
    public RequirementMovedEvent {
        Objects.requireNonNull(operatorId, "操作人不能为空");
        Objects.requireNonNull(movedAt, "移动时间不能为空");
        if (Objects.equals(oldParentId, newParentId)) {
            throw new IllegalArgumentException(
                    "移动事件的新旧父不能相同：" + oldParentId + "（无变化时不应发布本事件）");
        }
        if (affectedDescendants < 0) {
            throw new IllegalArgumentException("影响面不能为负数：" + affectedDescendants);
        }
    }
}
