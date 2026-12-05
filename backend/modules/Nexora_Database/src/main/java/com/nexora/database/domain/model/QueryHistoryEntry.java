package com.nexora.database.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.database.domain.DatabaseErrorCode;
import java.time.Instant;

/**
 * 查询历史条目（**日志式记录**，append-only，{@code 02} §五）。
 *
 * <p>不是聚合：没有更新路径 = 没有并发语义（仓储接口只有 append / list / deleteBefore）。
 * 「快照 + 引用并存」：连接名与用户名是**写入时刻的快照**（历史是「当时的记录」——
 * 改名/删连接不篡改旧史），{@code connectionId} 是引用（可回看、不可点跳转）。
 *
 * <h2>⚠️⚠️ 状态与计数列的「双向形状」（与库层 {@code ck_database_query_history_status_shape} 逐字对账）</h2>
 * <ul>
 *   <li>{@code REJECTED}：{@code violationRule} **必非空**、计数列**必空**；</li>
 *   <li>{@code SUCCEEDED / TRUNCATED}：规则号必空、**行数与耗时必非空且非负**；</li>
 *   <li>{@code TIMEOUT / FAILED}：规则号必空、行数必空（耗时允许有——「在第 N ms 中止」）。</li>
 * </ul>
 * <p>工厂方法按状态给出**类型正确**的形状（例如 {@link #rejected} 必须传规则号）——
 * 「顺手写错一行、历史里出现一个没有规则号的 REJECTED」在构造期就断了
 * （构造器与库层 CHECK 是同一约束的两个落点，{@code 03} §三 对账表）。
 */
public class QueryHistoryEntry {

    private Long id;

    private final long tenantId;

    private final long connectionId;

    /** 连接名快照（软删/改名后旧史仍可读）。 */
    private final String connectionNameSnapshot;

    private final long userId;

    /** 用户名快照。 */
    private final String usernameSnapshot;

    /** 执行时的默认库名快照（可空——连接未指定库时）。 */
    private final String databaseNameSnapshot;

    private final SqlText sqlText;

    private final QueryHistoryStatus status;

    /** 被拒时命中的检查器规则号 R1–R6（其余状态为 {@code null}）。 */
    private final String violationRule;

    /** 返回的行数（成功族必非空）。 */
    private final Integer rowCount;

    /** 耗时毫秒（成功族必非空；超时/失败可空）。 */
    private final Long elapsedMillis;

    private final Instant createdAt;

    /** 规范构造器（**私有**——走工厂，形状由状态决定）。 */
    private QueryHistoryEntry(
            long tenantId,
            long connectionId,
            String connectionNameSnapshot,
            long userId,
            String usernameSnapshot,
            String databaseNameSnapshot,
            SqlText sqlText,
            QueryHistoryStatus status,
            String violationRule,
            Integer rowCount,
            Long elapsedMillis,
            Instant createdAt) {
        this.id = null;
        this.tenantId = TenantContext.requireBusinessId(tenantId);
        this.connectionId = requirePositive(connectionId, "连接");
        this.connectionNameSnapshot = requireText(connectionNameSnapshot, "连接名快照");
        this.userId = requirePositive(userId, "用户");
        this.usernameSnapshot = requireText(usernameSnapshot, "用户名快照");
        this.databaseNameSnapshot = databaseNameSnapshot == null || databaseNameSnapshot.isBlank()
                ? null
                : databaseNameSnapshot.trim();
        if (sqlText == null) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_SQL_NOT_ALLOWED, "SQL 不能为空");
        }
        this.sqlText = sqlText;
        this.status = requireShape(status, violationRule, rowCount, elapsedMillis);
        this.violationRule = violationRule;
        this.rowCount = rowCount;
        this.elapsedMillis = elapsedMillis;
        this.createdAt = createdAt;
    }

    // ────────────────────────── 工厂（按状态给形状）──────────────────────────

    /**
     * 被检查器拒绝（**必带规则号**；计数列必空）。
     *
     * @param tenantId         租户
     * @param connectionId     连接
     * @param connectionName   连接名快照
     * @param userId           用户
     * @param username         用户名快照
     * @param databaseName     库名快照（可空）
     * @param sqlText          SQL 原文
     * @param violationRule    命中的规则号（R1–R6）
     * @param now              时间
     * @return 历史条目
     */
    public static QueryHistoryEntry rejected(
            long tenantId,
            long connectionId,
            String connectionName,
            long userId,
            String username,
            String databaseName,
            SqlText sqlText,
            String violationRule,
            Instant now) {
        if (violationRule == null || violationRule.isBlank()) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_SQL_NOT_ALLOWED, "被拒历史必须携带检查器规则号");
        }
        return new QueryHistoryEntry(
                tenantId, connectionId, connectionName, userId, username, databaseName, sqlText,
                QueryHistoryStatus.REJECTED, violationRule.trim(), null, null, now);
    }

    /**
     * 成功（行数与耗时必填）。
     *
     * @param tenantId       租户
     * @param connectionId   连接
     * @param connectionName 连接名快照
     * @param userId         用户
     * @param username       用户名快照
     * @param databaseName   库名快照（可空）
     * @param sqlText        SQL 原文
     * @param rowCount       返回行数
     * @param elapsedMillis  耗时毫秒
     * @param now            时间
     * @return 历史条目
     */
    public static QueryHistoryEntry succeeded(
            long tenantId,
            long connectionId,
            String connectionName,
            long userId,
            String username,
            String databaseName,
            SqlText sqlText,
            int rowCount,
            long elapsedMillis,
            Instant now) {
        return new QueryHistoryEntry(
                tenantId, connectionId, connectionName, userId, username, databaseName, sqlText,
                QueryHistoryStatus.SUCCEEDED, null, rowCount, elapsedMillis, now);
    }

    /**
     * 成功但被截断（**不是错误**——行数/耗时照填）。
     *
     * @param tenantId       租户
     * @param connectionId   连接
     * @param connectionName 连接名快照
     * @param userId         用户
     * @param username       用户名快照
     * @param databaseName   库名快照（可空）
     * @param sqlText        SQL 原文
     * @param rowCount       返回行数（= 帽值）
     * @param elapsedMillis  耗时毫秒
     * @param now            时间
     * @return 历史条目
     */
    public static QueryHistoryEntry truncated(
            long tenantId,
            long connectionId,
            String connectionName,
            long userId,
            String username,
            String databaseName,
            SqlText sqlText,
            int rowCount,
            long elapsedMillis,
            Instant now) {
        return new QueryHistoryEntry(
                tenantId, connectionId, connectionName, userId, username, databaseName, sqlText,
                QueryHistoryStatus.TRUNCATED, null, rowCount, elapsedMillis, now);
    }

    /**
     * 超时（耗时**可空**——「在第 N ms 中止」是已知信息，但不强求）。
     *
     * @param tenantId       租户
     * @param connectionId   连接
     * @param connectionName 连接名快照
     * @param userId         用户
     * @param username       用户名快照
     * @param databaseName   库名快照（可空）
     * @param sqlText        SQL 原文
     * @param elapsedMillis  耗时毫秒（可空）
     * @param now            时间
     * @return 历史条目
     */
    public static QueryHistoryEntry timeout(
            long tenantId,
            long connectionId,
            String connectionName,
            long userId,
            String username,
            String databaseName,
            SqlText sqlText,
            Long elapsedMillis,
            Instant now) {
        return new QueryHistoryEntry(
                tenantId, connectionId, connectionName, userId, username, databaseName, sqlText,
                QueryHistoryStatus.TIMEOUT, null, null, elapsedMillis, now);
    }

    /**
     * 执行失败（连接失败 / 认证失败 / 目标库报错）。
     *
     * @param tenantId       租户
     * @param connectionId   连接
     * @param connectionName 连接名快照
     * @param userId         用户
     * @param username       用户名快照
     * @param databaseName   库名快照（可空）
     * @param sqlText        SQL 原文
     * @param elapsedMillis  耗时毫秒（可空）
     * @param now            时间
     * @return 历史条目
     */
    public static QueryHistoryEntry failed(
            long tenantId,
            long connectionId,
            String connectionName,
            long userId,
            String username,
            String databaseName,
            SqlText sqlText,
            Long elapsedMillis,
            Instant now) {
        return new QueryHistoryEntry(
                tenantId, connectionId, connectionName, userId, username, databaseName, sqlText,
                QueryHistoryStatus.FAILED, null, null, elapsedMillis, now);
    }

    /**
     * 从持久层恢复（**仓储专用**；形状照旧校验——读到的也必须合法）。
     *
     * @param id                 主键
     * @param tenantId           租户
     * @param connectionId       连接
     * @param connectionName     连接名快照
     * @param userId             用户
     * @param username           用户名快照
     * @param databaseName       库名快照（可空）
     * @param sqlText            SQL 原文
     * @param status             状态名
     * @param violationRule      规则号（可空）
     * @param rowCount           行数（可空）
     * @param elapsedMillis      耗时（可空）
     * @param createdAt          时间
     * @return 历史条目
     */
    public static QueryHistoryEntry restore(
            Long id,
            long tenantId,
            long connectionId,
            String connectionName,
            long userId,
            String username,
            String databaseName,
            String sqlText,
            String status,
            String violationRule,
            Integer rowCount,
            Long elapsedMillis,
            Instant createdAt) {
        QueryHistoryStatus parsed;
        try {
            parsed = QueryHistoryStatus.valueOf(status);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_QUERY_FAILED, "历史状态非法：" + status);
        }
        QueryHistoryEntry entry = new QueryHistoryEntry(
                tenantId, connectionId, connectionName, userId, username, databaseName,
                new SqlText(sqlText), parsed, violationRule, rowCount, elapsedMillis, createdAt);
        entry.id = id;
        return entry;
    }

    // ────────────────────────── 形状校验（与库层 CHECK 逐字对账）──────────────────────────

    private static QueryHistoryStatus requireShape(
            QueryHistoryStatus status, String violationRule, Integer rowCount, Long elapsedMillis) {
        if (status == null) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_QUERY_FAILED, "历史状态不能为空");
        }
        switch (status) {
            case REJECTED -> {
                if (violationRule == null || violationRule.isBlank()
                        || rowCount != null || elapsedMillis != null) {
                    throw new NexoraException(
                            DatabaseErrorCode.DATABASE_SQL_NOT_ALLOWED,
                            "REJECTED 历史必须：有规则号、无行数、无耗时（双向形状）");
                }
            }
            case SUCCEEDED, TRUNCATED -> {
                if (violationRule != null || rowCount == null || rowCount < 0
                        || elapsedMillis == null || elapsedMillis < 0) {
                    throw new NexoraException(
                            DatabaseErrorCode.DATABASE_QUERY_FAILED,
                            status + " 历史必须：无规则号、有行数与耗时（非负）");
                }
            }
            case TIMEOUT, FAILED -> {
                if (violationRule != null || rowCount != null) {
                    throw new NexoraException(
                            DatabaseErrorCode.DATABASE_QUERY_FAILED,
                            status + " 历史必须：无规则号、无行数（耗时可有）");
                }
            }
            default -> throw new NexoraException(
                    DatabaseErrorCode.DATABASE_QUERY_FAILED, "未知状态：" + status);
        }
        return status;
    }

    private static long requirePositive(long value, String label) {
        if (value <= 0) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_QUERY_FAILED, label + "标识非法");
        }
        return value;
    }

    private static String requireText(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_QUERY_FAILED, label + "不能为空");
        }
        return value.trim();
    }

    // ────────────────────────── 读取 ──────────────────────────

    /** @return 主键（未持久化为 null） */
    public Long id() {
        return id;
    }

    /** @return 租户 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 连接标识 */
    public long connectionId() {
        return connectionId;
    }

    /** @return 连接名快照 */
    public String connectionNameSnapshot() {
        return connectionNameSnapshot;
    }

    /** @return 用户标识 */
    public long userId() {
        return userId;
    }

    /** @return 用户名快照 */
    public String usernameSnapshot() {
        return usernameSnapshot;
    }

    /** @return 库名快照（可空） */
    public String databaseNameSnapshot() {
        return databaseNameSnapshot;
    }

    /** @return SQL 原文 */
    public SqlText sqlText() {
        return sqlText;
    }

    /** @return 状态 */
    public QueryHistoryStatus status() {
        return status;
    }

    /** @return 规则号（仅 REJECTED） */
    public String violationRule() {
        return violationRule;
    }

    /** @return 行数（仅成功族） */
    public Integer rowCount() {
        return rowCount;
    }

    /** @return 耗时毫秒（成功族必非空） */
    public Long elapsedMillis() {
        return elapsedMillis;
    }

    /** @return 时间 */
    public Instant createdAt() {
        return createdAt;
    }
}
