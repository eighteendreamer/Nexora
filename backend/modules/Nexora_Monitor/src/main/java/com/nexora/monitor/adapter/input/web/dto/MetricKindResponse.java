package com.nexora.monitor.adapter.input.web.dto;

import com.nexora.monitor.application.MetricQueryService;

/**
 * 指标元信息的响应（{@code 04-api-contract} §2.1 端点 4）。
 *
 * <h2>⚠️ 这个端点存在的理由：前端<u>不硬编码</u>指标知识</h2>
 * <p>指标的<strong>取值、单位、聚合方式</strong>是本模块的领域知识（{@code 02} §7.1）。
 * 若前端硬编码一份，则<strong>加一个指标要改两处</strong>，
 * 而漏改的那一处<strong>不报错</strong>（只表现为「新指标的单位是空的」）。
 *
 * @param code           指标码
 * @param unit           单位
 * @param aggregation    聚合方式
 * @param needsDimension 是否需要 {@code dimension}（挂载点 / 网卡 / 设备）
 */
public record MetricKindResponse(
        String code, String unit, String aggregation, boolean needsDimension) {

    /**
     * 由应用层的元信息转换。
     *
     * @param info 应用层元信息
     * @return 响应
     */
    public static MetricKindResponse from(MetricQueryService.MetricKindInfo info) {
        return new MetricKindResponse(
                info.code(), info.unit(), info.aggregation(), info.needsDimension());
    }
}
