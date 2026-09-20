package com.nexora.project.adapter.input.web.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * 新建 / 修改里程碑请求。
 *
 * <p>对应 {@code 04-api-contract.md} §5。
 *
 * <p><strong>没有 {@code progress} 字段</strong>：里程碑的进度在 M08 由任务推导，
 * M06 不存也不猜（{@code 02-domain-model.md} §5）。请求里带 {@code progress}
 * 会被 Jackson 静默忽略——契约里明确写「不支持」，避免使用者以为它生效了。
 *
 * @param name        里程碑名称（1–128）
 * @param description 描述（≤ 2000），可为 {@code null}
 * @param targetDate  目标日期，可为 {@code null}
 * @param sortOrder   排序序号（≥ 0）
 */
public record SaveProjectMilestoneRequest(
        @NotBlank(message = "里程碑名称不能为空")
        @Size(max = 128, message = "里程碑名称不能超过 128 个字符")
        String name,
        @Size(max = 2000, message = "里程碑描述不能超过 2000 个字符") String description,
        LocalDate targetDate,
        @Min(value = 0, message = "排序序号不能为负数") Integer sortOrder) {
}
