package com.nexora.report.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;

/**
 * 名字（数据集 / 图表 / 看板共用 —— 同一形状，{@code MEMORY.md} 1.8①）。
 *
 * @param value 名字（已 trim）
 */
public record ReportName(String value) {

    /** 上限（与库层 `varchar(64)` 同宽）。 */
    public static final int MAX_LENGTH = 64;

    /**
     * 构造（校验形状）。
     *
     * @param value 原始值
     */
    public ReportName {
        if (value == null || value.isBlank()) {
            throw new NexoraException(ReportErrorCode.REPORT_NAME_INVALID, "名称不能为空");
        }
        value = value.trim();
        if (value.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_NAME_INVALID,
                    "名称不能超过 " + MAX_LENGTH + " 个字符，实际：" + value.length());
        }
        for (int index = 0; index < value.length(); index++) {
            char ch = value.charAt(index);
            if (ch < 0x20 || ch == 0x7F) {
                throw new NexoraException(ReportErrorCode.REPORT_NAME_INVALID, "名称不得包含控制字符");
            }
        }
    }

    /**
     * 构造（等价于 {@code new ReportName(value)} —— 供聚合调用，读起来更像工厂）。
     *
     * @param value 原始值
     * @return 值对象
     */
    public static ReportName of(String value) {
        return new ReportName(value);
    }
}
