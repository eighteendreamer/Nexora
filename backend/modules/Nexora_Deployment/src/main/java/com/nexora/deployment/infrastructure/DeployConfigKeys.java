package com.nexora.deployment.infrastructure;

/**
 * M15 的配置键（{@code 02-domain-model.md} §八 —— **恰好 4 个**，键集中在一处）。
 *
 * <p>照 M12/M13/M14/M17 同一纪律：键名不散写在调用点
 * （否则「有的调用点回落默认、有的不会」）。键<strong>不种植到 M04</strong>
 * （代码内缺省 + 租户可覆盖 —— 照既有模块）。
 *
 * <h2>⚠️⚠️ 不登记「不打算接线」的键</h2>
 * <p>M14 登记了 {@code max-concurrent-per-tenant} 却<strong>从未有执行点</strong>
 * （{@code ROADMAP} {@code O-54}）—— 那是「看起来可配、实际无效」的坑。
 * M15 的并发闸门是<strong>数据库唯一索引</strong>（{@code 01} D207），
 * 因此这里<strong>没有</strong>「租户级并发上限」这个键。
 *
 * <h2>⚠️ 两个上限刻意是<strong>常量</strong>而不是键</h2>
 * <p>健康检查的单次尝试超时（30 秒）与总时长上限（300 秒）——
 * 前者是「探活命令该多快返回」的工程判断，后者是不变式的右端。
 * 把它们做成键会让「4 个键」变成 6 个，且它们一旦可配，
 * 「健康检查能跑 20 分钟」就变成合法配置（{@code 02} §3.2 不变式 5 的目的正是挡住它）。
 */
public final class DeployConfigKeys {

    /** 每阶段输出截断上限（KB）。 */
    public static final String MAX_OUTPUT_KB = "nexora.deployment.release.max-output-kb";

    /** 健康检查重试**上限**（值对象用它夹取）。 */
    public static final String HEALTH_MAX_RETRIES = "nexora.deployment.health.max-retries";

    /** 健康检查间隔上限（秒）。 */
    public static final String HEALTH_MAX_INTERVAL_SECONDS =
            "nexora.deployment.health.max-interval-seconds";

    /** 单段命令长度上限。 */
    public static final String COMMAND_MAX_LENGTH = "nexora.deployment.command.max-length";

    /** 输出上限缺省（64 KB —— 与 {@code 02} §八 同尺）。 */
    public static final int DEFAULT_MAX_OUTPUT_KB = 64;

    /** 输出上限的硬上界（4 MiB = M10 门面的输出上限）。 */
    public static final int HARD_MAX_OUTPUT_KB = 4096;

    /** 命令长度缺省（4096 —— 与库层 CHECK 同尺）。 */
    public static final int DEFAULT_COMMAND_MAX_LENGTH = 4096;

    private DeployConfigKeys() {
    }
}
