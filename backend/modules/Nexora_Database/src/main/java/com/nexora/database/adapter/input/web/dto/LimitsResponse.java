package com.nexora.database.adapter.input.web.dto;

/**
 * 有效限额响应（{@code 04} 端点 11 —— 照 M13 端点 9 的手法：**前端不硬编码**）。
 *
 * <p>四个值都是**当前租户**的有效值（租户覆盖 → 平台默认 → 代码缺省；M04 不可用 → 缺省）。
 *
 * @param maxRows              行数帽
 * @param timeoutSeconds       超时秒数
 * @param maxResultMb          结果字节帽（MB）
 * @param historyRetentionDays 历史保留天数
 */
public record LimitsResponse(
        int maxRows,
        int timeoutSeconds,
        int maxResultMb,
        int historyRetentionDays) {

    /**
     * 装配。
     *
     * @param maxRows              行数帽
     * @param timeoutSeconds       超时秒数
     * @param maxResultMb          结果字节帽（MB）
     * @param historyRetentionDays 历史保留天数
     * @return 响应
     */
    public static LimitsResponse of(
            int maxRows, int timeoutSeconds, int maxResultMb, int historyRetentionDays) {
        return new LimitsResponse(maxRows, timeoutSeconds, maxResultMb, historyRetentionDays);
    }
}
