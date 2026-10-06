package com.nexora.resource.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * 确认「应用 → 项目」关联的请求体（{@code 04-api-contract} §3.5）。
 *
 * <h2>⚠️ {@code version} 必填</h2>
 * <p>{@code ResourceApplication} 是<strong>真聚合</strong> ——
 * 两个用户同时确认不同项目时，后一个应当收到 <strong>409</strong> 而不是<strong>静默覆盖</strong>。
 * <p>⚠️ 用 {@code Long} 而不是 {@code long}：{@code long} 在不传时会在<strong>拆箱处 NPE</strong>
 * （500），而 {@code Long} + {@code @NotNull} 给的是 <strong>400</strong>
 * （M10 交付时抓到过 6 处同类问题）。
 *
 * @param projectId 目标项目
 * @param version   乐观锁版本
 */
public record ConfirmLinkRequest(
        @NotNull(message = "projectId 不能为空")
        @Positive(message = "projectId 必须为正数")
        Long projectId,

        @NotNull(message = "version 不能为空")
        Long version) {
}
