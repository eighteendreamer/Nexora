package com.nexora.report.infrastructure;

/**
 * M18 的配置键（{@code 02} §九 —— <b>恰好 3 个</b>）。
 *
 * <p>⚠️ 上限类配置**只能收紧**（{@code MEMORY.md} 4.16）：三个都有硬上限常量，读处夹取。
 */
public final class ReportConfigKeys {

    /** 一次取数的行数上限（⚠️ 还会被 M17 的 10000 夹取）。 */
    public static final String ROWS_MAX = "nexora.report.rows.max";

    /** 聚合后的分组数上限。 */
    public static final String GROUPS_MAX = "nexora.report.groups.max";

    /** 列表分页上限。 */
    public static final String PAGE_MAX_SIZE = "nexora.report.page.max-size";

    /** 行数缺省（2000）。 */
    public static final int DEFAULT_ROWS_MAX = 2000;

    /** 行数硬上限（2000 —— 再大没有意义：M17 的上限是 10000，聚合在内存里做）。 */
    public static final int HARD_ROWS_MAX = 2000;

    /** 分组数缺省（500）。 */
    public static final int DEFAULT_GROUPS_MAX = 500;

    /** 分组数硬上限（500）。 */
    public static final int HARD_GROUPS_MAX = 500;

    /** 分页缺省（100）。 */
    public static final int DEFAULT_PAGE_MAX_SIZE = 100;

    /** 分页硬上限（500）。 */
    public static final int HARD_PAGE_MAX_SIZE = 500;

    private ReportConfigKeys() {
    }
}
