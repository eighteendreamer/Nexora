package com.nexora.log.application;

import com.nexora.log.domain.model.LogLine;

/**
 * 「立即采集」的结果（{@code 04} §3.5 —— ⚠️ <strong>失败不是错误</strong>）。
 *
 * <p>端点<strong>恒 200</strong>（源不存在才是 404）——「连不上」正是采集要测的东西。
 *
 * @param success     是否成功（读到并推送成功）
 * @param linesRead   读到的行数
 * @param linesPushed 推送的行数
 * @param failureKind 失败分类（成功时为 {@code null}）
 * @param detail      说明（**不含日志正文**；含 M10 的错误码提示等）
 */
public record CollectResult(
        boolean success, int linesRead, int linesPushed, String failureKind, String detail) {

    /**
     * 成功。
     *
     * @param linesRead   读到的行数
     * @param linesPushed 推送的行数
     * @return 结果
     */
    public static CollectResult success(int linesRead, int linesPushed) {
        return new CollectResult(true, linesRead, linesPushed, null, null);
    }

    /**
     * 失败。
     *
     * @param failureKind 失败分类
     * @param detail      说明
     * @return 结果
     */
    public static CollectResult failure(String failureKind, String detail) {
        return new CollectResult(false, 0, 0, failureKind, detail);
    }

    /**
     * 供装配器统计（不直接对外）。
     *
     * @param line 行
     * @return 该行的字节估算（用于日志；不是精确值）
     */
    static int roughBytes(LogLine line) {
        return line.line() == null ? 0 : line.line().length();
    }
}
