package com.nexora.monitor.adapter.input.web.dto;

import com.nexora.monitor.application.MetricQueryService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/**
 * 某台服务器最新一份样本的响应（{@code 04-api-contract} §2.1 端点 3）。
 *
 * <h2>⚠️ 「原样，不聚合」</h2>
 * <p>它返回<strong>最近一份原始样本</strong>的读数，<strong>不经过</strong> rollup ——
 * 因此它<strong>没有</strong> {@code avg}/{@code min}/{@code max} 三个统计量。
 * ⚠️ 需要<strong>一段曲线</strong>请用端点 2（{@code /metrics}）。
 *
 * <h2>⚠️ 需要维度的指标在这里是 {@code null}</h2>
 * <p>磁盘用量 / 网络 / IO 在「最新一份样本」上<strong>没有唯一值</strong> ——
 * 它们返回 {@code null}，而不是「随便取一条维度」或「求和」
 * （后两者都是<strong>看起来合理但语义不对</strong>的答案）。
 * → 要那些指标请用端点 2 并指定 {@code dimension}。
 *
 * @param sampledAt 采样时刻
 * @param metrics   指标码 → 读数（⚠️ 可为 {@code null}）
 */
public record LatestSampleResponse(Instant sampledAt, Map<String, BigDecimal> metrics) {

    /**
     * 由应用层样本转换。
     *
     * @param sample 应用层样本
     * @return 响应
     */
    public static LatestSampleResponse from(MetricQueryService.LatestSample sample) {
        return new LatestSampleResponse(
                sample.sampledAt(), OverviewResponse.toValues(sample.metrics()));
    }
}
