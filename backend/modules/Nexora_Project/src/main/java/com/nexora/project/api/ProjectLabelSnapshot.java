package com.nexora.project.api;

/**
 * 项目标签只读快照（跨模块契约）。
 *
 * <p>对应 {@code 04-api-contract.md} §10 的 {@code labelsOf}，供 M08 校验标签引用
 * （任务上挂的标签是否还存在于该项目）。
 *
 * <p><strong>标签是项目内私有的</strong>（决策 D29）：因此快照里同时带
 * {@code projectId}，调用方必须用它校验「这个标签确实属于那个项目」——
 * 只按 {@code labelId} 匹配会让「项目 A 的 {@code high}」与「项目 B 的 {@code high}」
 * 被当成同一个标签。
 *
 * <p><strong>{@code code} 不可变更</strong>：它会被 M08 引用，快照里给出来正是为了让
 * M08 能建立稳定的本地映射（{@code labelId} 是主键，{@code code} 是给人看的稳定标识）。
 *
 * @param id        标签标识
 * @param projectId 所属项目标识
 * @param code      标签编码（项目内唯一，创建后不可改）
 * @param name      标签名称
 * @param color     颜色（{@code #RRGGBB}），可为 {@code null}
 */
public record ProjectLabelSnapshot(
        long id,
        long projectId,
        String code,
        String name,
        String color) {
}
