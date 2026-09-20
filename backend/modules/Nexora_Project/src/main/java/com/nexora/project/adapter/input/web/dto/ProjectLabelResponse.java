package com.nexora.project.adapter.input.web.dto;

import com.nexora.project.application.query.ProjectLabelView;
import java.time.Instant;

/**
 * 标签响应。
 *
 * <p>对应 {@code 04-api-contract.md} §6.1。
 *
 * <p><strong>标签是项目内私有的</strong>（决策 D29）：{@code projectId} 与
 * {@code code} 一起才唯一确定一个标签。调用方不应把 {@code code} 当作全局标识
 * ——项目 A 的 {@code high} 与项目 B 的 {@code high} 是两个不同的标签。
 *
 * @param id        标签标识
 * @param projectId 项目标识
 * @param code      标签编码（项目内唯一）
 * @param name      标签名称
 * @param color     颜色（{@code #RRGGBB}），可为 {@code null}
 * @param sortOrder 排序序号
 * @param createdAt 创建时间
 * @param updatedAt 更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record ProjectLabelResponse(
        Long id,
        long projectId,
        String code,
        String name,
        String color,
        int sortOrder,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由读模型构造响应。
     *
     * @param view 标签读模型
     * @return 响应
     */
    public static ProjectLabelResponse from(ProjectLabelView view) {
        return new ProjectLabelResponse(
                view.id(),
                view.projectId(),
                view.code(),
                view.name(),
                view.color(),
                view.sortOrder(),
                view.createdAt(),
                view.updatedAt());
    }
}
