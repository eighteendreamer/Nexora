package com.nexora.ai.domain.model;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.Locale;

/**
 * 报表草稿的图表类型（**与 M18 的 8 种对齐**，但<b>本模块不依赖 M18</b>）。
 *
 * <h2>⚠️ 为什么复制一份枚举，而不是 import M18 的 {@code ChartType}</h2>
 * <p>{@code 01} D2211：本模块**不依赖 M18**（AI Report 只产出草稿）。
 * import 它的领域类会建立一条**生产依赖**，而那条依赖只在「生成草稿」时用到一次 ——
 * 代价是 M18 改内部模型时 M22 要跟着改。
 *
 * <h2>⚠️ 那怎么防止两边漂移</h2>
 * <p>`09` 有一条守卫（**在测试里**，不产生生产依赖）：断言本枚举的名字集合
 * **等于** M18 {@code ChartType} 的名字集合。M18 加第 9 种时它会红，
 * 逼人回来同步（否则 AI 永远生成不出那种图，而**没有任何报错**）。
 */
public enum DraftChartType {

    /** 表格。 */
    TABLE,

    /** 折线。 */
    LINE,

    /** 柱状。 */
    BAR,

    /** 面积。 */
    AREA,

    /** 饼图。 */
    PIE,

    /** 漏斗。 */
    FUNNEL,

    /** 单值指标。 */
    KPI,

    /** 排行。 */
    RANKING;

    /**
     * 解析（大小写不敏感）。
     *
     * @param raw 原始值
     * @return 枚举
     * @throws NexoraException 不在 8 种里（模型返回了别的）
     */
    public static DraftChartType parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "模型没有给出图表类型");
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID, "不支持的图表类型：" + raw);
        }
    }
}
