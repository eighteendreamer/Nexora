package com.nexora.ai.infrastructure;

/**
 * M22 的配置键（`01` §? —— <b>恰好 5 个</b>）。
 *
 * <p>⚠️ 上限类配置**读处夹取**（{@code MEMORY.md} 4.16）：每个都有硬上限常量，配置只能收紧。
 * ⚠️ 不登记「不打算接线」的键（`MEMORY.md` 7.2 的反面：假接线）。
 */
public final class AiConfigKeys {

    /** 上下文最大字符数（按 code point）。 */
    public static final String MAX_CONTEXT_CHARS = "nexora.ai.max-context-chars";

    /** 单次输出 token 上限（provider 未配时用）。 */
    public static final String MAX_OUTPUT_TOKENS = "nexora.ai.max-output-tokens";

    /** 调用超时（秒，provider 未配时用）。 */
    public static final String TIMEOUT_SECONDS = "nexora.ai.timeout-seconds";

    /** 租户每日调用上限（资源帽）。 */
    public static final String DAILY_CALL_LIMIT = "nexora.ai.daily-call-limit";

    /** 分页上限。 */
    public static final String PAGE_MAX_SIZE = "nexora.ai.page.max-size";

    /** 上下文缺省（40_000 字符 ≈ 10k token 量级）。 */
    public static final int DEFAULT_MAX_CONTEXT_CHARS = 40_000;

    /** 上下文硬上限（200_000 —— 与 `ChatMessage` 的单条上限同量级）。 */
    public static final int HARD_MAX_CONTEXT_CHARS = 200_000;

    /** 输出 token 缺省。 */
    public static final int DEFAULT_MAX_OUTPUT_TOKENS = 2048;

    /** 输出 token 硬上限（与 provider 的库层 CHECK 同值）。 */
    public static final int HARD_MAX_OUTPUT_TOKENS = 32_768;

    /** 超时缺省（秒）。 */
    public static final int DEFAULT_TIMEOUT_SECONDS = 30;

    /** 超时硬上限（秒）。 */
    public static final int HARD_TIMEOUT_SECONDS = 120;

    /** 日调用上限缺省。 */
    public static final int DEFAULT_DAILY_CALL_LIMIT = 200;

    /** 日调用上限硬上限。 */
    public static final int HARD_DAILY_CALL_LIMIT = 10_000;

    /** 分页缺省。 */
    public static final int DEFAULT_PAGE_MAX_SIZE = 100;

    /** 分页硬上限。 */
    public static final int HARD_PAGE_MAX_SIZE = 500;

    private AiConfigKeys() {
    }
}
