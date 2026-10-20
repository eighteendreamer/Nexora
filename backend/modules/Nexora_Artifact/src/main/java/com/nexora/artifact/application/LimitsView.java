package com.nexora.artifact.application;

/**
 * 限额视图（{@code 04} §2.4 端点 12）。
 *
 * <p>⚠️ 存在的理由：<b>前端不要在界面上硬编码上限</b>。
 * 「单文件 2 GiB」写死在对话框里，配置一收紧（租户改成 100 MiB），
 * 表单会放过 200 MiB 的上传，用户传完才被 400 拒 —— 白等一次上传。
 *
 * @param maxFileSizeBytes 单文件上限（字节）
 * @param maxRetentionDays 保留期上限（天）
 * @param pageMaxSize      分页上限（每页条数）
 */
public record LimitsView(long maxFileSizeBytes, int maxRetentionDays, int pageMaxSize) {

    /**
     * 装配。
     *
     * @param maxFileSizeBytes 单文件上限
     * @param maxRetentionDays 保留期上限
     * @param pageMaxSize      分页上限
     * @return 视图
     */
    public static LimitsView of(long maxFileSizeBytes, int maxRetentionDays, int pageMaxSize) {
        return new LimitsView(maxFileSizeBytes, maxRetentionDays, pageMaxSize);
    }
}
