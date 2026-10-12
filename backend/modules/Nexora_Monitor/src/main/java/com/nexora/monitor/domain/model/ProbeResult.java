package com.nexora.monitor.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.domain.MonitorErrorCode;
import java.time.Instant;

/**
 * 一次探测的结果（{@code 02-domain-model.md} §一 第 4 条）。
 *
 * <h2>⚠️ 它是<u>只读模型</u>，不是聚合</h2>
 * <p>判据是「<strong>它有没有需要被保护的不变式</strong>」——
 * 一次历史探测的结果<strong>不需要</strong>「加载整条历史才能追加一行」那种荒谬的聚合形状。
 * 但它<strong>仍然</strong>有一条形状不变式（见下），因此校验放在构造器。
 *
 * <h2>⚠️⚠️ 「成功」与「失败原因」必须<u>恰好</u>匹配（双向）</h2>
 * <p>库层 {@code ck_probe_result_shape} 与本节是<strong>同一条规则</strong>：
 * <pre>
 * (success AND failure_reason IS NULL) OR (NOT success AND failure_reason IS NOT NULL)
 * </pre>
 * ⚠️ <strong>两个方向都要拦</strong> —— 只写单向会让「成功却有失败原因」这种
 * 自相矛盾的行通过（实测：`03` §4.1 的用例 ⑤⑥ 两个方向都拦）。
 *
 * <h2>⚠️ {@code success} <u>没有</u>「未知」这一档</h2>
 * <p>与 {@link MetricBucket} 的可空值<strong>刻意不同</strong>：
 * 探测只有成 / 败两种结果，而「连不上」本身就是<strong>结果</strong>，不是「采不到」。
 * ⚠️ <strong>判据：只有「采不到」这个概念的类型才需要可空。</strong>
 *
 * @param id            标识，新建时为 {@code null}
 * @param tenantId      租户标识
 * @param probeId       探测项标识
 * @param probedAt      探测时刻
 * @param success       是否成功
 * @param latencyMs     耗时（毫秒），失败时也可能有（超时就是 5000）
 * @param statusCode    HTTP 状态码（仅 HTTP 探测）
 * @param failureReason 失败原因（成功时必须为 {@code null}）
 */
public record ProbeResult(
        Long id,
        long tenantId,
        long probeId,
        Instant probedAt,
        boolean success,
        Integer latencyMs,
        Integer statusCode,
        String failureReason) {

    /**
     * 失败原因的长度上限，与库层 {@code failure_reason varchar(64)} 一致。
     */
    public static final int FAILURE_REASON_MAX_LENGTH = 64;

    /**
     * 构造并校验（与库层 {@code ck_probe_result_shape} 同源）。
     *
     * @throws NexoraException 形状不自洽
     */
    public ProbeResult {
        if (tenantId <= 0) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_NOT_FOUND, "租户标识必须为正数：" + tenantId);
        }
        if (probeId <= 0) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_NOT_FOUND, "探测项标识必须为正数：" + probeId);
        }
        if (probedAt == null) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_NOT_FOUND, "探测时刻不可为空");
        }
        // ⚠️ 双向：成功 ⇔ 没有失败原因。
        if (success == (failureReason != null)) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_NOT_FOUND,
                    "成功与失败原因不自洽：success=" + success + ", failureReason=" + failureReason);
        }
        if (failureReason != null && failureReason.length() > FAILURE_REASON_MAX_LENGTH) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_NOT_FOUND,
                    "失败原因不能超过 " + FAILURE_REASON_MAX_LENGTH + " 个字符：" + failureReason);
        }
        if (latencyMs != null && latencyMs < 0) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_NOT_FOUND, "耗时不能为负：" + latencyMs);
        }
    }

    /**
     * 成功的一次探测。
     *
     * @param tenantId   租户
     * @param probeId    探测项
     * @param probedAt   时刻
     * @param latencyMs  耗时
     * @param statusCode HTTP 状态码，可为 {@code null}
     * @return 结果
     */
    public static ProbeResult success(
            long tenantId, long probeId, Instant probedAt, Integer latencyMs, Integer statusCode) {
        return new ProbeResult(null, tenantId, probeId, probedAt, true, latencyMs, statusCode, null);
    }

    /**
     * 失败的一次探测。
     *
     * @param tenantId      租户
     * @param probeId       探测项
     * @param probedAt      时刻
     * @param latencyMs     耗时，可为 {@code null}
     * @param statusCode    HTTP 状态码，可为 {@code null}
     * @param failureReason 失败原因（<strong>必填</strong>）
     * @return 结果
     */
    public static ProbeResult failure(
            long tenantId,
            long probeId,
            Instant probedAt,
            Integer latencyMs,
            Integer statusCode,
            String failureReason) {
        return new ProbeResult(
                null, tenantId, probeId, probedAt, false, latencyMs, statusCode, failureReason);
    }

    /**
     * 带标识的副本（仓储回填主键后返回）。
     *
     * @param newId 新标识
     * @return 副本
     */
    public ProbeResult withId(Long newId) {
        return new ProbeResult(
                newId, tenantId, probeId, probedAt, success, latencyMs, statusCode, failureReason);
    }
}
