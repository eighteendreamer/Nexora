package com.nexora.report.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;
import java.util.Locale;

/**
 * 图表类型（{@code 02} §3.3 —— §28 列出的 **8 种**）。
 *
 * <h2>⚠️ 类型与载荷的搭配</h2>
 * <p>见 {@link ChartType#requirePayload(int, int)} —— 它是 {@code 02} §3.2 那张矩阵的
 * <b>唯一应用层实现</b>（库层的 {@code ck_report_chart_type_payload} 是第二道）。
 */
public enum ChartType {

    /** 表格（原始行，不分组、不聚合）。 */
    TABLE,

    /** 折线。 */
    LINE,

    /** 柱状。 */
    BAR,

    /** 面积。 */
    AREA,

    /** 饼图。 */
    PIE,

    /** 漏斗（⚠️ 值需递减 —— 前端会重排）。 */
    FUNNEL,

    /** 单值指标（全部行聚合，无分组）。 */
    KPI,

    /** 排行（1 维度 + 1 度量，按度量降序）。 */
    RANKING;

    /**
     * 解析（大小写不敏感）。
     *
     * @param raw 原始值（可空）
     * @return 枚举
     * @throws NexoraException 不在 8 种里（400）
     */
    public static ChartType parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(ReportErrorCode.REPORT_CHART_TYPE_INVALID, "必须指定图表类型");
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (ChartType type : values()) {
            if (type.name().equals(normalized)) {
                return type;
            }
        }
        throw new NexoraException(
                ReportErrorCode.REPORT_CHART_TYPE_INVALID,
                "图表类型只能是 TABLE / LINE / BAR / AREA / PIE / FUNNEL / KPI / RANKING，实际：" + raw);
    }

    /**
     * 校验「类型 × 维度数 × 度量数」的搭配（{@code 02} §3.2 的矩阵）。
     *
     * <p>⚠️ 这是**拒绝无效组合**的唯一实现。只校验「类型合法」而不管搭配，
     * 会让用户配出「饼图 + 两个度量」→ 前端只能画一个（另一个静默丢掉）。
     *
     * @param dimensionCount 维度（分组列）个数
     * @param metricCount    度量个数
     * @throws NexoraException 搭配不合法（400）
     */
    public void requirePayload(int dimensionCount, int metricCount) {
        boolean valid = switch (this) {
            case TABLE -> dimensionCount == 0 && metricCount == 0;
            case KPI -> dimensionCount == 0 && metricCount == 1;
            case PIE, FUNNEL, RANKING -> dimensionCount == 1 && metricCount == 1;
            case LINE, BAR, AREA -> dimensionCount >= 1 && dimensionCount <= 2
                    && metricCount >= 1 && metricCount <= 5;
        };
        if (!valid) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_CHART_TYPE_INVALID,
                    name() + " 不支持当前配置（维度 " + dimensionCount + " 个 / 度量 "
                            + metricCount + " 个）—— 见接口文档的搭配表");
        }
    }

    /**
     * 是否走聚合（{@code TABLE} 是唯一不聚合的类型）。
     *
     * @return {@code true} 表示需要聚合
     */
    public boolean aggregates() {
        return this != TABLE;
    }
}
