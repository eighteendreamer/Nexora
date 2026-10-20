package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.regex.Pattern;

/**
 * 用量记录（{@code 02} §7.1 —— <b>只记不扣</b>，append-only）。
 *
 * <h2>⚠️ 它不参与计费</h2>
 * <p>v1 出账仍按套餐价（{@code 01} D2109）。用量记录的价值是「将来做按量计费时的
 * <b>唯一历史来源</b>」—— 现在不记，将来就没有基线。
 *
 * <p>⚠️ {@code occurredAt} 是<b>业务发生时间</b>，不是入库时间（补报的用量要能如实落位）。
 *
 * @param id         标识
 * @param tenantId   租户
 * @param metric     指标名（如 `api.calls`）
 * @param quantity   数量（`> 0`）
 * @param occurredAt 发生时间
 */
public record UsageRecord(Long id, long tenantId, String metric, long quantity, Instant occurredAt) {

    /** 指标名正则（与库层 CHECK 同源）。 */
    private static final Pattern METRIC = Pattern.compile("^[a-z][a-z0-9.]{1,63}$");

    /**
     * 构造（校验）。
     *
     * @param id         标识
     * @param tenantId   租户
     * @param metric     指标
     * @param quantity   数量
     * @param occurredAt 发生时间
     */
    public UsageRecord {
        if (metric == null || !METRIC.matcher(metric.trim()).matches()) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID,
                    "用量指标名必须以小写字母开头、只含小写字母数字与点、2–64 字符，实际：" + metric);
        }
        metric = metric.trim();
        if (quantity <= 0) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "用量必须大于 0：" + quantity);
        }
        if (occurredAt == null) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "必须指定用量发生时间");
        }
    }

    /**
     * 新建（未落库）。
     *
     * @param tenantId   租户
     * @param metric     指标
     * @param quantity   数量
     * @param occurredAt 发生时间
     * @return 记录
     */
    public static UsageRecord create(
            long tenantId, String metric, long quantity, Instant occurredAt) {
        return new UsageRecord(null, tenantId, metric, quantity, occurredAt);
    }
}
