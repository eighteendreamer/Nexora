package com.nexora.notification.adapter.input.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 整体替换偏好请求（{@code 04-api-contract} §3.5 端点 16）。
 *
 * <p>⚠️ 语义是「这份清单<strong>就是</strong>全部」—— 不在列表里的组合 = <strong>默认开启</strong>。
 * 因此「取消勾选」必须<strong>显式</strong>发出 {@code enabled = false}。
 *
 * @param items 完整清单（可为空 = 全部恢复默认）
 */
public record ReplacePreferencesRequest(@NotNull(message = "清单不能为空（空清单表示全部恢复默认）")
        @Valid List<Item> items) {

    /**
     * 一条偏好。
     *
     * @param channel  渠道名
     * @param category 分类
     * @param enabled  是否接收
     */
    public record Item(
            @NotBlank(message = "渠道不能为空") String channel,
            @NotBlank(message = "分类不能为空") String category,
            @NotNull(message = "enabled 不能为空（缺省不会表达「取消勾选」）") Boolean enabled) {
    }
}
