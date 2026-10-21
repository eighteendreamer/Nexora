package com.nexora.ai.domain.model;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.Locale;

/**
 * 报表草稿的聚合方式（**与 M18 的 5 种对齐**，同样不依赖 M18）。
 *
 * <p>⚠️ 与 {@link DraftChartType} 同一取舍与同一条守卫（见其类注释）。
 */
public enum DraftAggregation {

    /** 求和。 */
    SUM,

    /** 平均。 */
    AVG,

    /** 计数。 */
    COUNT,

    /** 最小。 */
    MIN,

    /** 最大。 */
    MAX;

    /**
     * 解析（大小写不敏感）。
     *
     * @param raw 原始值
     * @return 枚举
     * @throws NexoraException 不在 5 种里
     */
    public static DraftAggregation parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "度量缺少聚合方式");
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID, "不支持的聚合方式：" + raw);
        }
    }
}
