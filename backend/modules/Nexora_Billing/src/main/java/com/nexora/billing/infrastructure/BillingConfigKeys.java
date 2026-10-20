package com.nexora.billing.infrastructure;

/**
 * M21 的配置键（{@code 01} §十二 —— <b>恰好 3 个</b>）。
 *
 * <p>⚠️ 上限类配置**读处夹取**（{@code MEMORY.md} 4.16）：三个都有硬上限常量，配置只能收紧。
 */
public final class BillingConfigKeys {

    /** 试用天数上限。 */
    public static final String TRIAL_DAYS_MAX = "nexora.billing.trial-days.max";

    /** 逾期宽限期上限（天）。 */
    public static final String GRACE_DAYS_MAX = "nexora.billing.grace-days.max";

    /** 分页上限。 */
    public static final String PAGE_MAX_SIZE = "nexora.billing.page.max-size";

    /** 试用缺省（30 天）。 */
    public static final int DEFAULT_TRIAL_DAYS_MAX = 30;

    /** 试用硬上限（90 天 —— 与库层 CHECK 同值）。 */
    public static final int HARD_TRIAL_DAYS_MAX = 90;

    /** 宽限期缺省（15 天）。 */
    public static final int DEFAULT_GRACE_DAYS_MAX = 15;

    /** 宽限期硬上限（60 天）。 */
    public static final int HARD_GRACE_DAYS_MAX = 60;

    /** 分页缺省（100）。 */
    public static final int DEFAULT_PAGE_MAX_SIZE = 100;

    /** 分页硬上限（500）。 */
    public static final int HARD_PAGE_MAX_SIZE = 500;

    private BillingConfigKeys() {
    }
}
