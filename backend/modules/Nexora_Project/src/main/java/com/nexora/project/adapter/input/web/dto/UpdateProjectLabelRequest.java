package com.nexora.project.adapter.input.web.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 修改标签请求。
 *
 * <p>对应 {@code 04-api-contract.md} §6.1 的 {@code PATCH}。
 *
 * <p><strong>没有 {@code code} 字段</strong>：标签编码创建后不可修改
 * （{@code 02-domain-model.md} §6）——它会被 M08 引用，改编码会让已经挂在
 * 任务上的标签失去指向，而那种错误只在别人的看板里显现。
 * 与创建请求分成两个类型，是为了让「PATCH 不需要传 code」这件事
 * 在类型上就成立，而不是靠调用方记住。
 *
 * @param name      标签名称（1–64）
 * @param color     颜色（{@code #RRGGBB}），可为 {@code null}（不修改）
 * @param sortOrder 排序序号（≥ 0），可为 {@code null}（不修改）
 */
public record UpdateProjectLabelRequest(
        @NotBlank(message = "标签名称不能为空")
        @Size(max = 64, message = "标签名称不能超过 64 个字符")
        String name,
        @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "标签颜色必须是 #RRGGBB 格式")
        String color,
        @Min(value = 0, message = "排序序号不能为负数") Integer sortOrder) {
}
