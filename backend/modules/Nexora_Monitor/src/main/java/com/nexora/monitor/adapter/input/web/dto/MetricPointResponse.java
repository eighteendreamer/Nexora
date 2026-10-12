package com.nexora.monitor.adapter.input.web.dto;

import com.nexora.monitor.domain.model.MetricBucket;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * 一个聚合桶的响应（{@code 04-api-contract} §3.1 的 {@code points} 元素）。
 *
 * <h2>⚠️⚠️ 三个统计量可为 {@code null} —— 前端必须画<u>断点</u>，不是 0</h2>
 * <p>它对应「窗口内没有可用的值」（{@code 02} §6.1）。
 * ⚠️ <strong>把 null 渲染成 0 会让「一台死掉的机器看起来 CPU 空闲」</strong>。
 *
 * <p>⚠️ {@code sampleCount} 与 {@code avg} 是<strong>两个问题</strong>：
 * 前者答「采了几次」，后者答「值是多少」。⚠️
 * {@code sampleCount > 0} 而 {@code avg == null} <strong>是合法的</strong>
 * （「采了 N 次但一次也没读到」）—— 前端<strong>不能</strong>用
 * {@code sampleCount == 0} 代替「有没有值」。
 *
 * @param bucketStart 桶起点（ISO-8601 带偏移）
 * @param avg         均值，可为 {@code null}
 * @param min         最小值，可为 {@code null}
 * @param max         最大值，可为 {@code null}
 * @param sampleCount 窗口内的样本行数
 */
public record MetricPointResponse(
        Instant bucketStart, BigDecimal avg, BigDecimal min, BigDecimal max, int sampleCount) {

    /**
     * 由领域桶转换。
     *
     * @param bucket 领域桶（桶起点是 <strong>epoch 秒</strong>，这里转成时刻）
     * @return 响应
     */
    public static MetricPointResponse from(MetricBucket bucket) {
        return new MetricPointResponse(
                Instant.ofEpochSecond(bucket.bucketStart()),
                bucket.avg(),
                bucket.min(),
                bucket.max(),
                bucket.sampleCount());
    }
}
