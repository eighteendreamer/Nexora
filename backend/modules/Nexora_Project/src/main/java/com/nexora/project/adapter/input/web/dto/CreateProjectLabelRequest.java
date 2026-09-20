package com.nexora.project.adapter.input.web.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 新建 / 修改标签请求。
 *
 * <p>对应 {@code 04-api-contract.md} §6.1。
 *
 * <p><strong>{@code code} 创建后不可修改</strong>：它会被 M08 引用
 * （{@code 02-domain-model.md} §6）。更新接口忽略该字段——改编码会让已经挂在
 * 任务上的标签失去指向，而那种错误只在别人看板里显现。
 *
 * <p>{@code color} 用正则而不是自定义校验器：格式固定为 {@code #RRGGBB}，
 * 空值表示「未指定颜色」（契约允许为空）。
 *
 * @param code      标签编码（{@code ^[a-z][a-z0-9_-]{1,63}$}，项目内唯一，创建后不可改）
 * @param name      标签名称（1–64）
 * @param color     颜色（{@code #RRGGBB}），可为 {@code null}
 * @param sortOrder 排序序号（≥ 0）
 */
public record CreateProjectLabelRequest(
        @NotBlank(message = "标签编码不能为空")
        @Pattern(
                regexp = "^[a-z][a-z0-9_-]{1,63}$",
                message = "标签编码必须小写字母开头、由小写字母数字与下划线/连字符组成")
        String code,
        @NotBlank(message = "标签名称不能为空")
        @Size(max = 64, message = "标签名称不能超过 64 个字符")
        String name,
        @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "标签颜色必须是 #RRGGBB 格式")
        String color,
        @Min(value = 0, message = "排序序号不能为负数") Integer sortOrder) {
}
