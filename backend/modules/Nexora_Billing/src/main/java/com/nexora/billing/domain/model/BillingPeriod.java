package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Locale;

/**
 * 计费周期（**只有两种**）。
 *
 * <h2>⚠️ 周期推进用 {@code plusMonths} / {@code plusYears}，不是「+30 天」</h2>
 * <p>「月付」在 2 月只有 28 天 —— 加 30 天会让周期**逐月漂移**，一年后账期错位。
 * 用日历加法的另一个后果是「1 月 31 日 + 1 月 = 2 月 28 日」（PG / Java 都会夹取），
 * 而那是**正确**的业务语义（下个账期在 2 月最后一天）。
 *
 * <p>⚠️ 时区固定 **UTC**：账期是「记账口径」，不该随用户所在时区变化
 * （`MEMORY.md` 3.1⑧ 的反面：不做 `extract` 那类依赖会话时区的运算）。
 */
public enum BillingPeriod {

    /** 月付。 */
    MONTH,

    /** 年付。 */
    YEAR;

    /**
     * 解析（大小写不敏感）。
     *
     * @param raw 原始值
     * @return 周期
     * @throws NexoraException 非法（400）
     */
    public static BillingPeriod parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(BillingErrorCode.BILLING_AMOUNT_INVALID, "必须指定计费周期");
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (BillingPeriod period : values()) {
            if (period.name().equals(normalized)) {
                return period;
            }
        }
        throw new NexoraException(
                BillingErrorCode.BILLING_AMOUNT_INVALID,
                "计费周期只能是 MONTH 或 YEAR，实际：" + raw);
    }

    /**
     * 从某时刻推进一个周期（⚠️ 日历加法，UTC）。
     *
     * @param start 起点
     * @return 下一个周期的同一时刻
     */
    public Instant advance(Instant start) {
        ZonedDateTime zoned = start.atZone(ZoneOffset.UTC);
        ZonedDateTime next = this == MONTH ? zoned.plusMonths(1) : zoned.plusYears(1);
        return next.toInstant();
    }
}
