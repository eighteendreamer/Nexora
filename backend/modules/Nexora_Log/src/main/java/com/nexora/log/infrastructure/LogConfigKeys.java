package com.nexora.log.infrastructure;

/**
 * 本模块的配置键与默认值（{@code 02-domain-model.md} §八）。
 *
 * <h2>⚠️ 只有两个键 —— 不预定义「没人读」的键</h2>
 * <ul>
 *   <li>{@link #RETENTION_DAYS} —— ⚠️ <strong>只用于</strong>：查询窗口夹紧 + 页面文案。
 *       它<strong>不承诺改变删除行为</strong>（删除由 Loki 的 compactor 执行 ——
 *       {@code 01} D107 逐字登记了这个语义：「配了 7 天但 Loki 还是留 30 天」是
 *       <strong>已知的不一致</strong>）；</li>
 *   <li>{@link #QUERY_MAX_SPAN_HOURS} —— 单次查询区间的上限（{@code 01} D106 的红线）。</li>
 * </ul>
 * <p>⚠️ 采集间隔上限 / limit 上限等<strong>本身是代码常量</strong>（{@code LogSource} /
 * {@code LogQuery} 里），不占配置位 —— 写一个没人读的键只会让下一个人以为它有效。
 *
 * <h2>⚠️ 键名：{@code <平台>.<模块>.<域>.<项>}</h2>
 * <p>与 M04 的 {@code ConfigKey} 值对象兼容；「租户覆盖 + 平台默认」的回落由 M04 承担。
 */
public final class LogConfigKeys {

    /** 日志保留天数（⚠️ 只用于夹紧与文案 —— 见类注释）。 */
    public static final String RETENTION_DAYS = "nexora.log.retention-days";

    /** 单次查询区间的上限（小时）。 */
    public static final String QUERY_MAX_SPAN_HOURS = "nexora.log.query.max-span-hours";

    /** 保留期缺省（{@code 02} §八：30 天 —— 与 E1 实测的 Loki 缺省一致）。 */
    public static final int DEFAULT_RETENTION_DAYS = 30;

    /** 跨度上限缺省（{@code 02} §八：168 小时 = 7 天 —— 防「拉整个保留期」）。 */
    public static final int DEFAULT_QUERY_MAX_SPAN_HOURS = 168;

    /** 保留期上界（超过视为非法 → 夹回缺省；10 年是「没人会配得更大」的量级）。 */
    public static final int MAX_RETENTION_DAYS = 3650;

    /** 跨度上界（超过视为非法 → 夹回缺省；一年）。 */
    public static final int MAX_QUERY_MAX_SPAN_HOURS = 8760;

    private LogConfigKeys() {
    }
}
