package com.nexora.project.application.query;

import com.nexora.project.domain.model.ProjectLabel;
import java.time.Instant;

/**
 * 标签读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §6.1 的 {@code GET} 响应项。
 *
 * <p>{@code color} 是可空值对象，摊平成字符串后 {@code null} 表示「未指定颜色」
 * ——契约里 {@code color} 允许为空。
 *
 * @param id        标签标识
 * @param projectId 项目标识
 * @param code      标签编码（项目内唯一，创建后不可改）
 * @param name      标签名称
 * @param color     颜色（{@code #RRGGBB}），可为 {@code null}
 * @param sortOrder 排序序号
 * @param createdAt 创建时间
 * @param updatedAt 更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record ProjectLabelView(
        Long id,
        long projectId,
        String code,
        String name,
        String color,
        int sortOrder,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由标签聚合构造读模型。
     *
     * @param label 标签
     * @return 读模型
     */
    public static ProjectLabelView of(ProjectLabel label) {
        return new ProjectLabelView(
                label.id(),
                label.projectId(),
                label.code().value(),
                label.name(),
                label.color() == null ? null : label.color().value(),
                label.sortOrder(),
                label.createdAt(),
                label.updatedAt());
    }
}
