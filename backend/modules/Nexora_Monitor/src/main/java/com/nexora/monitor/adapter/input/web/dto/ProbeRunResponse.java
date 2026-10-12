package com.nexora.monitor.adapter.input.web.dto;

import com.nexora.monitor.domain.model.ProbeResult;

/**
 * 「立即探测一次」的响应（{@code 04-api-contract} §3.3）。
 *
 * <h2>⚠️⚠️ 探测失败返回 <u>200</u>，不是 4xx</h2>
 * <p>「连不上」<strong>正是这个端点要测的东西</strong>（{@code MEMORY.md} 4.17：
 * 端口的失败用<strong>返回值</strong>表达）。若返回 4xx，
 * 调用方<strong>分不清</strong>「我的请求有问题」与「目标不通」。
 *
 * <p>⚠️ 本记录<strong>只有契约 §3.3 的那 4 个字段</strong> ——
 * 探测时刻请到端点 9（探测记录）里看，那里才是它的家。
 *
 * @param success       是否成功
 * @param latencyMs     耗时（毫秒），可为 {@code null}
 * @param statusCode    HTTP 状态码，可为 {@code null}
 * @param failureReason 失败原因（成功时为 {@code null}）；⚠️ <strong>不含目标地址</strong>
 */
public record ProbeRunResponse(
        boolean success, Integer latencyMs, Integer statusCode, String failureReason) {

    /**
     * 由领域对象转换。
     *
     * @param result 探测结果
     * @return 响应
     */
    public static ProbeRunResponse from(ProbeResult result) {
        return new ProbeRunResponse(
                result.success(), result.latencyMs(), result.statusCode(), result.failureReason());
    }
}
