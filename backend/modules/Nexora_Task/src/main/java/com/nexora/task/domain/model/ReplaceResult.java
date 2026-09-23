package com.nexora.task.domain.model;

import java.util.List;

/**
 * 「整体替换」型关联操作的结果（需求关联 / 标签关联共用）。
 *
 * <p>整体替换 = 删掉不在新集合里的、插入新增的（{@code 02-domain-model.md} §11）。
 * 返回差集让调用方（命令服务）能据此：
 * <ol>
 *   <li>发带差集的事件（{@code TaskRequirementLinkedEvent} /
 *       {@code TaskLabelChangedEvent}）；</li>
 *   <li>判断是否发生了实际变化（两个集合都空时<strong>不发</strong>事件）。</li>
 * </ol>
 *
 * <p><strong>为什么用 {@code List<Long>} 而不是 {@code Set} </strong>：
 * 事件的载荷纪律要求「集合用 {@code List<Long>}」（{@code 02-domain-model.md} §12.3），
 * 而这里的结果直接喂给事件构造器，保持同一种形状少一层转换。
 * 差集本身无重复（由 SQL 的 {@code NOT IN} / {@code IN} 保证）。
 *
 * @param removed 被摘掉的 id（替换前有、替换后没有）
 * @param added   新挂上的 id（替换前没有、替换后有）
 */
public record ReplaceResult(List<Long> removed, List<Long> added) {

    public ReplaceResult {
        removed = removed == null ? List.of() : List.copyOf(removed);
        added = added == null ? List.of() : List.copyOf(added);
    }

    /**
     * 是否没有任何变化。
     *
     * @return 两个差集都为空返回 {@code true}
     */
    public boolean isEmpty() {
        return removed.isEmpty() && added.isEmpty();
    }
}
