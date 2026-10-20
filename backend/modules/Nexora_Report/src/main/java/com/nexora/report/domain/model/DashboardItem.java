package com.nexora.report.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 看板里的一个网格项（{@code 02} §4.2）。
 *
 * <h2>⚠️ 12 列网格</h2>
 * <p>{@code x ∈ [0,11]}、{@code w ∈ [1,12]}、{@code y ≥ 0}、{@code h ∈ [1,12]}、
 * 且 **{@code x + w ≤ 12}** —— 最后这条是最容易漏的（漏了图会溢出画布）。
 *
 * @param chartId 图表
 * @param x       列偏移
 * @param y       行偏移
 * @param w       宽度（格）
 * @param h       高度（格）
 */
public record DashboardItem(long chartId, int x, int y, int w, int h) {

    /** 网格列数。 */
    public static final int GRID_COLUMNS = 12;

    /** 高度上限。 */
    public static final int MAX_HEIGHT = 12;

    /**
     * 构造（校验单格边界）。
     *
     * @param chartId 图表
     * @param x       列偏移
     * @param y       行偏移
     * @param w       宽度
     * @param h       高度
     */
    public DashboardItem {
        if (chartId <= 0) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_LAYOUT_INVALID, "布局项必须指定图表（chartId）");
        }
        if (x < 0 || x >= GRID_COLUMNS || w < 1 || w > GRID_COLUMNS || x + w > GRID_COLUMNS) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_LAYOUT_INVALID,
                    "横向越界：x=" + x + "、w=" + w + "（12 列网格，且 x+w ≤ 12）");
        }
        if (y < 0) {
            throw new NexoraException(ReportErrorCode.REPORT_LAYOUT_INVALID, "y 不能为负：" + y);
        }
        if (h < 1 || h > MAX_HEIGHT) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_LAYOUT_INVALID, "h 必须在 1–" + MAX_HEIGHT + " 之间：" + h);
        }
    }

    /**
     * 解析一组布局项（**集合级**：≤24 项、图表不重复）。
     *
     * @param raw 原始列表（可空 → 空）
     * @return 不可变列表
     * @throws NexoraException 非法（400）
     */
    public static List<DashboardItem> parseList(List<DashboardItem> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        if (raw.size() > 24) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_LAYOUT_INVALID, "一个看板最多 24 个图表，实际：" + raw.size());
        }
        Set<Long> seen = new HashSet<>();
        for (DashboardItem item : raw) {
            if (!seen.add(item.chartId())) {
                throw new NexoraException(
                        ReportErrorCode.REPORT_LAYOUT_INVALID,
                        "同一图表不能在一个看板里出现两次：" + item.chartId());
            }
        }
        return List.copyOf(new ArrayList<>(raw));
    }
}
