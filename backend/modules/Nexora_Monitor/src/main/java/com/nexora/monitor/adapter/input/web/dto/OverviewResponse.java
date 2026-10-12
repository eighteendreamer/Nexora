package com.nexora.monitor.adapter.input.web.dto;

import com.nexora.monitor.application.MetricQueryService;
import com.nexora.monitor.domain.model.AlertState;
import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.model.MetricValue;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 总览的响应（{@code 04-api-contract} §3.2）。
 *
 * <h2>⚠️ 服务器清单<u>包含离线</u>的那些</h2>
 * <p>清单来自 M10 的「本租户服务器」而不是「有样本的服务器」——
 * ⚠️ 用后者会让<strong>一台已经死掉的服务器从总览里消失</strong>，
 * 而它正是<strong>最需要被看见</strong>的一台（且不报错，只表现为「列表短了一点」）。
 *
 * @param servers     服务器卡片
 * @param alertCounts 告警计数（⚠️ <strong>四个键都在</strong> —— 见下）
 */
public record OverviewResponse(List<ServerCard> servers, Map<String, Long> alertCounts) {

    /**
     * 一张服务器卡片。
     *
     * @param serverId  服务器标识
     * @param name      名称
     * @param online    在线状态（<strong>来自 M10 的心跳判定</strong>，本模块不重复判定）
     * @param metrics   指标码 → 读数（⚠️ <strong>可为 {@code null}</strong> —— 「未知」不是 0）
     * @param sampledAt ⚠️ <strong>「这份数据有多新」的唯一依据</strong> ——
     *                  前端必须显示它，否则「曲线不动」与「数据停了」分不清；
     *                  <strong>从未采过时为 {@code null}</strong>
     */
    public record ServerCard(
            long serverId,
            String name,
            boolean online,
            Map<String, BigDecimal> metrics,
            Instant sampledAt) {

        /**
         * 由应用层卡片转换。
         *
         * @param card 应用层卡片
         * @return 响应
         */
        public static ServerCard from(MetricQueryService.ServerCard card) {
            return new ServerCard(
                    card.serverId(), card.name(), card.online(), toValues(card.metrics()), card.sampledAt());
        }
    }

    /**
     * 由应用层总览转换。
     *
     * @param overview 应用层总览
     * @return 响应
     */
    public static OverviewResponse from(MetricQueryService.Overview overview) {
        Map<String, Long> counts = new LinkedHashMap<>();
        // ⚠️ 固定按枚举顺序输出四个键 —— 让响应形状**稳定**（前端不必处理「键有时不在」）。
        for (AlertState state : AlertState.values()) {
            counts.put(state.name(), overview.alertCounts().getOrDefault(state, 0L));
        }
        return new OverviewResponse(
                overview.servers().stream().map(ServerCard::from).toList(), counts);
    }

    /**
     * 指标 → 读数（<strong>未知转成 {@code null}</strong>，不是 0）。
     *
     * @param values 领域读数
     * @return 指标码 → 十进制值（可为 {@code null}）
     */
    static Map<String, BigDecimal> toValues(Map<MetricKind, MetricValue> values) {
        Map<String, BigDecimal> result = new LinkedHashMap<>();
        for (Map.Entry<MetricKind, MetricValue> entry : values.entrySet()) {
            // ⚠️ 未知 → null（**不是 0**）：前端据此画断点 / 显示「—」。
            result.put(entry.getKey().code(), entry.getValue().isUnknown() ? null : entry.getValue().value());
        }
        return result;
    }
}
