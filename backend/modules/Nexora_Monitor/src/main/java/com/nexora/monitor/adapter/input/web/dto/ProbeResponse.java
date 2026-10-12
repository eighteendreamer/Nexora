package com.nexora.monitor.adapter.input.web.dto;

import com.nexora.monitor.domain.model.Probe;
import com.nexora.monitor.domain.model.ProbeResult;

/**
 * 探测项的响应（{@code 04-api-contract} §2.2 端点 5 / 6 / 7）。
 *
 * <h2>⚠️ 回显 {@code version}</h2>
 * <p>客户端下一次 {@code PATCH} 要带上它 —— 不回显会让「乐观锁」变成
 * 「每次都冲突」或「客户端猜一个版本」。
 *
 * <h2>⚠️ {@code target} 原样回显</h2>
 * <p>它是<strong>用户自己配的</strong>，回显不构成泄露；
 * ⚠️ 但<strong>探测的失败原因</strong>不回显具体地址（见 {@link ProbeResultResponse}）。
 *
 * @param id               标识
 * @param serverId         归属服务器，可为 {@code null}（仅 HTTP）
 * @param kind             探测类型
 * @param target           目标字符串
 * @param intervalSeconds  探测间隔（秒）
 * @param timeoutMillis    单次超时（毫秒）
 * @param failureThreshold 连续失败阈值
 * @param enabled          是否启用
 * @param version          乐观锁版本
 */
public record ProbeResponse(
        long id,
        Long serverId,
        String kind,
        String target,
        int intervalSeconds,
        int timeoutMillis,
        int failureThreshold,
        boolean enabled,
        long version) {

    /**
     * 由领域对象转换。
     *
     * @param probe 探测项
     * @return 响应
     */
    public static ProbeResponse from(Probe probe) {
        return new ProbeResponse(
                probe.id(),
                probe.serverId(),
                probe.kind().name(),
                probe.target().value(),
                probe.intervalSeconds(),
                probe.timeoutMillis(),
                probe.failureThreshold(),
                probe.enabled(),
                probe.version());
    }

    /**
     * 探测记录（{@code 04} §2.3 端点 9 的列表元素）。
     *
     * @param probedAt      探测时刻
     * @param success       是否成功
     * @param latencyMs     耗时（毫秒），可为 {@code null}
     * @param statusCode    HTTP 状态码，可为 {@code null}
     * @param failureReason 失败原因（成功时为 {@code null}）
     */
    public record Result(
            java.time.Instant probedAt,
            boolean success,
            Integer latencyMs,
            Integer statusCode,
            String failureReason) {

        /**
         * 由领域对象转换。
         *
         * @param result 探测结果
         * @return 响应
         */
        public static Result from(ProbeResult result) {
            return new Result(
                    result.probedAt(),
                    result.success(),
                    result.latencyMs(),
                    result.statusCode(),
                    result.failureReason());
        }
    }
}
