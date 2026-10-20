package com.nexora.artifact.infrastructure;

/**
 * M16 的配置键（{@code 02} §七 —— <b>恰好 3 个</b>，键集中在一处）。
 *
 * <p>照 M12/M13/M14/M15/M17 同一纪律：键名不散写在调用点
 * （否则「有的调用点回落默认、有的不会」）。键<b>不种植到 M04</b>
 * （代码内缺省 + 租户可覆盖 —— 照既有模块）。
 *
 * <h2>⚠️ 上限类配置<u>只能收紧</u></h2>
 * <p>{@link #HARD_MAX_SIZE_BYTES} 与 {@link #HARD_MAX_RETENTION_DAYS} 是<b>常量</b>
 * （与库层 CHECK 同值），配置读出来一律夹到它们以内
 * （{@code MEMORY.md} 4.16：不可逆 / 边界类配置在读取处夹取）。
 * 否则「把上限配成 10 GiB」会让登记通过、落库被 CHECK 拒 —— 用户看到 500。
 */
public final class ArtifactConfigKeys {

    /**
     * 单文件上限（<b>MiB</b>；登记时校验，<b>不读字节</b>）。
     *
     * <p>⚠️⚠️ <b>实现期修正（2026-10-20）：单位从「字节」改为「MiB」</b>。
     * {@code 02} §七 原本定的是 {@code nexora.artifact.file.max-size-bytes}
     * 默认 {@code 2147483648}（2 GiB）—— 但 M04 的 {@code SystemConfigFacade}
     * <b>只有 {@code findInt}</b>（{@code findString} / {@code findBoolean}），没有 {@code findLong}。
     * 而 {@code Integer.MAX_VALUE = 2147483647}，<b>比 2 GiB 小 1</b> ——
     * 默认值本身就读不出来（截断成负数或被 M04 拒）。
     * 改为 MiB 后默认值 {@code 2048} 远在 int 范围内，且界面上「2048 MiB」比
     * 「2147483648 字节」更可读。{@code 02} §七 已回写。
     */
    public static final String FILE_MAX_SIZE_MIB = "nexora.artifact.file.max-size-mib";

    /** 保留期上限（天）。 */
    public static final String RETENTION_MAX_DAYS = "nexora.artifact.retention.max-days";

    /** 分页上限（每页条数）。 */
    public static final String PAGE_MAX_SIZE = "nexora.artifact.page.max-size";

    /** 单文件上限缺省（2048 MiB = 2 GiB —— 与 {@code 02} §七 同尺）。 */
    public static final int DEFAULT_MAX_SIZE_MIB = 2048;

    /** 单文件上限硬上界（2048 MiB —— 与库层 {@code ck_artifact_size} 同值）。 */
    public static final int HARD_MAX_SIZE_MIB = 2048;

    /** MiB → 字节的换算（{@code 1024 * 1024}）。 */
    public static final long BYTES_PER_MIB = 1024L * 1024L;

    /** 单文件上限硬上界（2 GiB —— 与库层 {@code ck_artifact_size} 同值）。 */
    public static final long HARD_MAX_SIZE_BYTES = 2_147_483_648L;

    /** 保留期缺省（3650 天）。 */
    public static final int DEFAULT_MAX_RETENTION_DAYS = 3650;

    /** 保留期硬上界（3650 天 —— 与库层 {@code ck_artifact_repo_retention} 同值）。 */
    public static final int HARD_MAX_RETENTION_DAYS = 3650;

    /** 分页缺省（100）。 */
    public static final int DEFAULT_PAGE_MAX_SIZE = 100;

    /** 分页硬上界（500 —— 防「pageSize=1000000」拖垮一次查询）。 */
    public static final int HARD_PAGE_MAX_SIZE = 500;

    private ArtifactConfigKeys() {
    }
}
