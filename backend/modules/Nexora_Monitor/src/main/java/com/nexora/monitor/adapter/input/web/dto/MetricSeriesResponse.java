package com.nexora.monitor.adapter.input.web.dto;

import com.nexora.monitor.application.MetricQueryService;
import java.util.List;

/**
 * 指标序列的响应（{@code 04-api-contract} §3.1）。
 *
 * <h2>⚠️⚠️ 三个回显字段都是<u>必须</u>的</h2>
 * <table border="1">
 *   <caption>为什么不能省</caption>
 *   <tr><th>字段</th><th>为什么必须回显</th></tr>
 *   <tr><td>{@code granularity}</td>
 *       <td>服务端<strong>按 {@code maxPoints} 选档</strong> —— 客户端要能解释
 *           「同样的曲线为什么点数不同」</td></tr>
 *   <tr><td>{@code aggregation}</td>
 *       <td>计数器的值是<strong>速率</strong>（已差分）——
 *           前端<strong>不能</strong>再对它做「累计」类处理</td></tr>
 *   <tr><td>{@code unit}</td>
 *       <td>图表的 y 轴单位（前端<strong>不硬编码</strong>指标知识）</td></tr>
 * </table>
 *
 * @param kind        指标码
 * @param unit        单位
 * @param aggregation 聚合方式（{@code GAUGE} / {@code COUNTER}）
 * @param granularity 档位（{@code M5} / {@code H1} / {@code D1}）
 * @param points      桶（⚠️ {@code avg} 可为 {@code null} —— 画断点，不是 0）
 */
public record MetricSeriesResponse(
        String kind,
        String unit,
        String aggregation,
        String granularity,
        List<MetricPointResponse> points) {

    /**
     * 由应用层的序列转换。
     *
     * @param series 应用层序列
     * @return 响应
     */
    public static MetricSeriesResponse from(MetricQueryService.MetricSeries series) {
        return new MetricSeriesResponse(
                series.kind().code(),
                series.unit(),
                series.aggregation(),
                series.granularity().name(),
                series.points().stream().map(MetricPointResponse::from).toList());
    }
}
