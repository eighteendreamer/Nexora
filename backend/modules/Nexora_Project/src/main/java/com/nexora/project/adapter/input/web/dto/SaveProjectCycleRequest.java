package com.nexora.project.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * 新建 / 修改迭代请求。
 *
 * <p>对应 {@code 04-api-contract.md} §4。{@code POST} 与 {@code PATCH} 共用本请求：
 * 两者接受的字段完全一致，分成两个类会让「它们是不是同一个形状」需要对照才能回答。
 *
 * <p><strong>{@code startDate} / {@code endDate} 不在 DTO 上做「起 ≤ 止」校验</strong>：
 * 该判定属于领域层（{@code DateRange}），在 DTO 上再写一次会让规则有两处实现。
 * 入口只做「非空」这一层基础校验（契约 §1.2 要求 Jakarta Validation 做基础校验）。
 *
 * @param name      迭代名（1–64）
 * @param goal      迭代目标（≤ 2000），可为 {@code null}
 * @param startDate 起始日期
 * @param endDate   结束日期
 */
public record SaveProjectCycleRequest(
        @NotBlank(message = "迭代名称不能为空")
        @Size(max = 64, message = "迭代名称不能超过 64 个字符")
        String name,
        @Size(max = 2000, message = "迭代目标不能超过 2000 个字符") String goal,
        LocalDate startDate,
        LocalDate endDate) {
}
