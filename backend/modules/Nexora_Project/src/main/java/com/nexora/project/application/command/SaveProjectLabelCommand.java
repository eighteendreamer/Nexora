package com.nexora.project.application.command;

/**
 * 保存项目标签命令（新建与更新共用）。
 *
 * <p>对应 {@code 04-api-contract.md} §6.1。
 *
 * <p><strong>{@code code} 只在新建时生效</strong>：标签编码创建后不可改
 * （它会被 M08 引用），更新路径刻意不接受它——契约里也没有这个字段。
 *
 * @param code      标签编码（仅新建时使用）
 * @param name      标签名称
 * @param color     颜色（{@code #RRGGBB}），可为 {@code null}
 * @param sortOrder 排序序号，≥ 0
 */
public record SaveProjectLabelCommand(
        String code,
        String name,
        String color,
        Integer sortOrder) {
}
