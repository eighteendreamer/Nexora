package com.nexora.report.domain.model;

import com.nexora.report.domain.ReportErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.Locale;

/**
 * 数据集参数的类型（**只有两种**）。
 *
 * <p>⚠️ 类型决定**替换时要不要加引号**（{@code 01} §十一）：
 * {@link #TEXT} 加单引号并转义；{@link #NUMBER} 解析成 {@code BigDecimal} 后**不加引号**。
 * 这是本模块唯一的注入面。
 */
public enum ParameterType {

    /** 文本（单引号包裹 + {@code ''} 转义）。 */
    TEXT,

    /** 数字（{@code BigDecimal} 解析成功才不加引号）。 */
    NUMBER;

    /**
     * 解析（可空 → {@link #TEXT}）。
     *
     * @param raw 原始值
     * @return 枚举
     * @throws NexoraException 非法值（400）
     */
    public static ParameterType parseOrText(String raw) {
        if (raw == null || raw.isBlank()) {
            return TEXT;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (ParameterType type : values()) {
            if (type.name().equals(normalized)) {
                return type;
            }
        }
        throw new NexoraException(
                ReportErrorCode.REPORT_PARAMETER_INVALID,
                "参数类型只能是 TEXT 或 NUMBER，实际：" + raw);
    }
}
