package com.nexora.monitor.domain.model;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 一条<strong>原始样本</strong>（{@code 02-domain-model.md} §7.2 的聚合输入）。
 *
 * <h2>⚠️ {@code value} 可空 —— 「采不到」不是 0</h2>
 * <p>M10 的 {@code MetricSampleSnapshot} <strong>所有数值字段都可为 null</strong>
 * （它自己的 javadoc 逐字写着「若把 {@code null} 转成 0，那么『CPU 0%』与『没采到』
 * 在消费方那里<strong>不可区分</strong>」）。
 * 因此本记录<strong>刻意不做任何默认值</strong>。
 *
 * <p>⚠️ <strong>它是领域侧的类型，不是 M10 的 api 类型</strong> ——
 * 适配器负责把 {@code MetricSampleSnapshot} 映射成本记录
 * （领域层不认识 M10 的 {@code api} 包）。
 *
 * @param epochSecond 采样时刻（epoch 秒）
 * @param value       读数，可为 {@code null}（表示<strong>采不到</strong>）
 */
public record MetricSample(long epochSecond, BigDecimal value) {

    /**
     * 从时刻构造。
     *
     * @param at    采样时刻
     * @param value 读数
     * @return 样本
     */
    public static MetricSample at(Instant at, BigDecimal value) {
        return new MetricSample(at.getEpochSecond(), value);
    }

    /**
     * 读数是否<strong>采不到</strong>。
     *
     * @return 为 {@code null} 时返回 {@code true}
     */
    public boolean missing() {
        return value == null;
    }
}
