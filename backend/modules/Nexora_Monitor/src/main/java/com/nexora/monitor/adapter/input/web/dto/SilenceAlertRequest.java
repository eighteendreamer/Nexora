package com.nexora.monitor.adapter.input.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * 静默告警的请求（{@code 04-api-contract} §3.4）。
 *
 * <h2>⚠️ 上限 10080 分钟（7 天）</h2>
 * <p>与 {@code Alert.MAX_SILENCE_MINUTES} 一致 ——
 * 「永久静默」不是一个静默期，那是<strong>停用规则</strong>，应该去改规则。
 * ⚠️ 允许无限期静默会让「告警被悄悄关掉」而<strong>没有人知道</strong>。
 *
 * @param minutes 静默分钟数（0–10080；<strong>0 表示立即解除</strong>）
 */
public record SilenceAlertRequest(
        @NotNull @Min(0) @Max(10080) Integer minutes) {
}
