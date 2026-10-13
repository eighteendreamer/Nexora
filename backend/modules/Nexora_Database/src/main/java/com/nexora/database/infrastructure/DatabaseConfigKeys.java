package com.nexora.database.infrastructure;

/**
 * 本模块的配置键与默认值（{@code 02-domain-model.md} §八）。
 *
 * <h2>⚠️ 恰好四个键 —— 不预定义「没人读」的键</h2>
 * <ul>
 *   <li>{@link #QUERY_MAX_ROWS}（10000）、{@link #QUERY_TIMEOUT_SECONDS}（10）、
 *       {@link #QUERY_MAX_RESULT_MB}（20）—— §62 的三条数据库查询限制；</li>
 *   <li>{@link #HISTORY_RETENTION_DAYS}（30）—— 历史保留（D109）。</li>
 * </ul>
 * <p>⚠️ 元数据表层条数上限（{@code MAX_TABLE_LIMIT}）等<strong>本身是代码常量</strong>
 * （{@code SchemaQueryService} / {@code JdbcDatabaseAccessAdapter} 里）——不占配置位，
 * 写一个没人读的键只会让下一个人以为它有效（M13 {@code LogConfigKeys} 同款纪律）。
 *
 * <h2>⚠️ 键名：{@code <平台>.<模块>.<域>.<项>}</h2>
 * <p>与 M04 的 {@code ConfigKey} 值对象兼容；「租户覆盖 + 平台默认」的回落由 M04 承担；
 * <strong>不种植到 M04 的平台默认清单</strong>（照 M12/M13 先例：代码内缺省 + 租户覆盖）。
 */
public final class DatabaseConfigKeys {

    /** 单次查询的行数帽（§62）。 */
    public static final String QUERY_MAX_ROWS = "nexora.database.query.max-rows";

    /** 单次查询的超时秒数（§62）。 */
    public static final String QUERY_TIMEOUT_SECONDS = "nexora.database.query.timeout-seconds";

    /** 单次查询的结果字节帽（MB；§62）。 */
    public static final String QUERY_MAX_RESULT_MB = "nexora.database.query.max-result-mb";

    /** 查询历史保留天数（D109）。 */
    public static final String HISTORY_RETENTION_DAYS = "nexora.database.history.retention-days";

    /** 行数帽缺省（§62：10,000 行）。 */
    public static final int DEFAULT_QUERY_MAX_ROWS = 10_000;

    /** 超时缺省（§62：10 秒）。 */
    public static final int DEFAULT_QUERY_TIMEOUT_SECONDS = 10;

    /** 字节帽缺省（§62：20MB）。 */
    public static final int DEFAULT_QUERY_MAX_RESULT_MB = 20;

    /** 历史保留缺省（天）。 */
    public static final int DEFAULT_HISTORY_RETENTION_DAYS = 30;

    /** 行数帽上界（超过视为非法 → 夹回缺省；100 万行已是「没人会配得更大」的量级）。 */
    public static final int MAX_QUERY_MAX_ROWS = 1_000_000;

    /** 超时上界（5 分钟——再长不如用别的通道）。 */
    public static final int MAX_QUERY_TIMEOUT_SECONDS = 300;

    /** 字节帽上界（1GB）。 */
    public static final int MAX_QUERY_MAX_RESULT_MB = 1024;

    /** 保留期上界（10 年）。 */
    public static final int MAX_HISTORY_RETENTION_DAYS = 3650;

    private DatabaseConfigKeys() {
    }
}
