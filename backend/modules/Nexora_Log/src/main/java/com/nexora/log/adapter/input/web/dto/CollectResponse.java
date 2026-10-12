package com.nexora.log.adapter.input.web.dto;

import com.nexora.log.application.CollectResult;

/**
 * 「立即采集」的响应（{@code 04} §3.5 —— **恒 200**，源不存在才是 404）。
 *
 * <h2>⚠️ 失败也是 200：{@code success:false} 是<u>结果</u>不是错误</h2>
 * <p>「连不上」正是采集要测的东西 —— 报 4xx 会让调用方把
 * 「我的请求有问题」与「服务器不通」混起来。
 *
 * @param success     是否成功
 * @param linesRead   读到的行数
 * @param linesPushed 推送的行数
 * @param failureKind 失败分类（成功时为 {@code null}；五种：
 *                    {@code UNREACHABLE} / {@code TIMEOUT} / {@code NO_CREDENTIAL} /
 *                    {@code BLOCKED} / {@code STORAGE_DOWN}，另有 {@code SERVER_GONE} /
 *                    {@code READ_FAILED} 两种实现期补充）
 * @param detail      说明（可空）
 */
public record CollectResponse(
        boolean success, int linesRead, int linesPushed, String failureKind, String detail) {

    /**
     * 由服务结果转换。
     *
     * @param result 服务结果
     * @return 响应
     */
    public static CollectResponse from(CollectResult result) {
        return new CollectResponse(
                result.success(), result.linesRead(), result.linesPushed(),
                result.failureKind(), result.detail());
    }
}
