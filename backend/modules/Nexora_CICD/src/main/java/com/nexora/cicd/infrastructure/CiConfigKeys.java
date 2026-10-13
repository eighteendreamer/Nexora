package com.nexora.cicd.infrastructure;

/**
 * M14 的配置键（{@code 02-domain-model.md} §八——**恰好 4 个**，键集中在一处）。
 *
 * <p>照 M12/M13/M17 同一纪律：键名不散写在调用点（否则「有的调用点回落默认、有的不会」）。
 * 键**不种植到 M04**（代码内缺省 + 租户可覆盖——照既有模块）。
 */
public final class CiConfigKeys {

    /** 运行 / 日志 / 旧修订的保留天数。 */
    public static final String RUN_RETENTION_DAYS = "nexora.cicd.run.retention-days";

    /** 单步缺省超时（秒）。 */
    public static final String STEP_TIMEOUT_SECONDS = "nexora.cicd.step.timeout-seconds";

    /** 租户级并发 run 上限。 */
    public static final String RUN_MAX_CONCURRENT = "nexora.cicd.run.max-concurrent-per-tenant";

    /** 单个日志段上限（KB）。 */
    public static final String LOG_SEGMENT_MAX_KB = "nexora.cicd.log.segment-max-kb";

    /** 保留天数缺省（30——待拍板 6 的建议默认）。 */
    public static final int DEFAULT_RUN_RETENTION_DAYS = 30;

    /** 保留天数上界（365——夹取纪律）。 */
    public static final int MAX_RUN_RETENTION_DAYS = 365;

    /** 单步超时缺省（秒）。 */
    public static final int DEFAULT_STEP_TIMEOUT_SECONDS = 600;

    /** 单步超时上界 = **M10 门面的硬上限 600s**（{@code 01} D1——用户只能给更小值）。 */
    public static final int MAX_STEP_TIMEOUT_SECONDS = 600;

    /** 并发上限缺省（3——先登记，扫描/闸门按它夹取）。 */
    public static final int DEFAULT_RUN_MAX_CONCURRENT = 3;

    /** 并发上限的上界（32）。 */
    public static final int MAX_RUN_MAX_CONCURRENT = 32;

    /** 段上限缺省（KB——与 {@code 03} 的列注释同尺）。 */
    public static final int DEFAULT_LOG_SEGMENT_MAX_KB = 256;

    /** 段上限的上界（4 MB——M10 门面输出上限的整段形态）。 */
    public static final int MAX_LOG_SEGMENT_MAX_KB = 4096;

    private CiConfigKeys() {
    }
}
