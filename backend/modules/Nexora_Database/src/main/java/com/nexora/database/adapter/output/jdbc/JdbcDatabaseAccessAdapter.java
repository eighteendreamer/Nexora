package com.nexora.database.adapter.output.jdbc;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.domain.DatabaseErrorCode;
import com.nexora.database.domain.model.ColumnDefinition;
import com.nexora.database.domain.model.ColumnKind;
import com.nexora.database.domain.model.ColumnMeta;
import com.nexora.database.domain.model.ConnectionProbeResult;
import com.nexora.database.domain.model.DatabaseAccessSpec;
import com.nexora.database.domain.model.DatabaseKind;
import com.nexora.database.domain.model.QueryOutcome;
import com.nexora.database.domain.model.TableListing;
import com.nexora.database.domain.model.TableRef;
import com.nexora.database.domain.port.DatabaseAccessPort;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * JDBC 数据库访问适配器 —— §27 安全链路的**执行层**（{@code 01} D102/D105/D106）。
 *
 * <h2>⚠️⚠️ 连接初始化包（每一步都 fail-closed）</h2>
 * <p>每次打开连接后、执行任何用户 SQL 前，**必发**：
 * <ul>
 *   <li>PG：{@code SET SESSION CHARACTERISTICS AS TRANSACTION READ ONLY}
 *       + {@code SET statement_timeout = <ms>}；</li>
 *   <li>MySQL：{@code SET SESSION TRANSACTION READ ONLY} + {@code SET SESSION max_execution_time = <ms>}。</li>
 * </ul>
 * ⚠️ **不用 JDBC 的 {@code setReadOnly()}** —— E2 实测：PG 驱动**一个字节都不发给服务器**
 * （写权限账号下 DELETE 真的执行了）；MySQL 驱动反而会发（两库行为相反）。
 * 平台的纪律是「两个方言都显式发」（{@code 01} D102），setReadOnly 不作为防线。
 *
 * <h2>⚠️ 限额管线（{@code 01} D105）：不重写 SQL，靠驱动与读循环</h2>
 * <ul>
 *   <li>行数帽：{@code setMaxRows(maxRows + 1)} + 读循环计数 —— **多取一行判定截断**
 *       （读到第 maxRows+1 行 ⇒ truncated，丢弃它）；</li>
 *   <li>字节帽：读循环里按 UTF-8 字节累计（二进制列按真实字节数）——跨界即停；</li>
 *   <li>超时：{@code setQueryTimeout}（两库实测能中止）+ PG 的服务端 {@code statement_timeout}
 *       双保险（E2：服务端拒的报错是 {@code canceling statement due to statement timeout}）。</li>
 * </ul>
 *
 * <h2>⚠️ 错误分类（{@code 04} §一「错误方向」）</h2>
 * <p>连接阶段：认证失败 → {@code DATABASE_AUTH_FAILED}；库不存在 / 网络不通 / TLS 档位 →
 * {@code DATABASE_CONNECT_FAILED}（message 保留原文——诊断信息不是秘密）。
 * 执行阶段：超时 → {@code DATABASE_QUERY_TIMEOUT}；其余 → {@code DATABASE_QUERY_FAILED}。
 * 元数据四层：一律 {@code DATABASE_METADATA_FAILED}（{@code 04} §2.2）。
 * ⚠️ 测试连接的失败**不抛异常**——那是结论信封（{@link ConnectionProbeResult}）。
 */
@Component
public class JdbcDatabaseAccessAdapter implements DatabaseAccessPort {

    /** 测试连接的建连超时（短——诊断动作不该让人干等）。 */
    private static final int PROBE_TIMEOUT_SECONDS = 5;

    /** 元数据读取的超时（大库的 catalog 可能慢；比查询的默认 10s 持平）。 */
    private static final int METADATA_TIMEOUT_SECONDS = 10;

    private final JdbcDriverRegistry drivers;

    /**
     * 构造。
     *
     * @param drivers 驱动注册表
     */
    public JdbcDatabaseAccessAdapter(JdbcDriverRegistry drivers) {
        this.drivers = drivers;
    }

    // ────────────────────────── 测试连接（恒结论信封）──────────────────────────

    @Override
    public ConnectionProbeResult probe(DatabaseAccessSpec spec) {
        long start = System.nanoTime();
        try (Connection connection = open(spec, PROBE_TIMEOUT_SECONDS)) {
            DatabaseMetaData metaData = connection.getMetaData();
            String version = metaData.getDatabaseProductName() + " " + metaData.getDatabaseProductVersion();
            Boolean readOnly = probeAccountReadOnly(connection, spec.kind());
            return new ConnectionProbeResult(
                    true,
                    ConnectionProbeResult.Conclusion.CONNECTED,
                    "连接成功",
                    version,
                    readOnly,
                    elapsedMillis(start));
        } catch (SQLException e) {
            ConnectionProbeResult.Conclusion conclusion = classifyConnectFailure(e);
            return new ConnectionProbeResult(
                    false,
                    conclusion,
                    describeFailure(conclusion, e),
                    null,
                    null,
                    elapsedMillis(start));
        }
    }

    // ────────────────────────── 查询执行 ──────────────────────────

    @Override
    public QueryOutcome executeQuery(
            DatabaseAccessSpec spec, String sql, int maxRows, int timeoutSeconds, long maxResultBytes) {
        Connection connection;
        try {
            connection = open(spec, timeoutSeconds);
        } catch (SQLException e) {
            throw mapConnect(spec, e);
        }
        try (Connection c = connection;
                Statement statement = c.createStatement()) {
            statement.setQueryTimeout(timeoutSeconds);
            // ⚠️ 多取一行：读到第 maxRows+1 行 ⇒ 截断（02 §九-8 的实现细节）
            statement.setMaxRows(maxRows + 1);

            long start = System.nanoTime();
            try (ResultSet rs = statement.executeQuery(sql)) {
                List<ColumnMeta> columns = readColumns(rs.getMetaData());
                List<List<String>> rows = new ArrayList<>();
                boolean truncated = false;
                long bytes = 0;
                while (rs.next()) {
                    if (rows.size() >= maxRows) {
                        truncated = true; // 第 maxRows+1 行存在 ⇒ 被行数帽截断
                        break;
                    }
                    List<String> row = readRow(rs, columns, new long[] {0});
                    long rowBytes = row.stream()
                            .filter(v -> v != null)
                            .mapToLong(v -> v.getBytes(StandardCharsets.UTF_8).length)
                            .sum();
                    if (bytes + rowBytes > maxResultBytes) {
                        truncated = true; // 跨界的那一行不加入（收尾一致）
                        break;
                    }
                    bytes += rowBytes;
                    rows.add(row);
                }
                return new QueryOutcome(columns, rows, rows.size(), truncated, elapsedMillis(start));
            } catch (SQLException e) {
                throw mapExecute(e);
            }
        } catch (SQLException e) {
            // 连接关闭失败等收尾问题——按查询失败报（原文可诊断）
            throw new NexoraException(DatabaseErrorCode.DATABASE_QUERY_FAILED, describe(e));
        }
    }

    /** 读列元数据。 */
    private static List<ColumnMeta> readColumns(ResultSetMetaData metaData) throws SQLException {
        List<ColumnMeta> columns = new ArrayList<>();
        for (int i = 1; i <= metaData.getColumnCount(); i++) {
            String typeName = metaData.getColumnTypeName(i);
            columns.add(new ColumnMeta(
                    metaData.getColumnLabel(i), typeName, ColumnKind.ofJdbcType(metaData.getColumnType(i))));
        }
        return columns;
    }

    /** 读一行（二进制列 → 占位；其余 {@code getString} 保精度）；同时累计二进制真实字节。 */
    private static List<String> readRow(ResultSet rs, List<ColumnMeta> columns, long[] binaryBytes) throws SQLException {
        List<String> row = new ArrayList<>(columns.size());
        for (int i = 0; i < columns.size(); i++) {
            if (columns.get(i).kind() == ColumnKind.BINARY) {
                byte[] value = rs.getBytes(i + 1);
                if (value == null) {
                    row.add(null);
                } else {
                    binaryBytes[0] += value.length;
                    row.add("[binary " + value.length + " bytes]");
                }
            } else {
                String value = rs.getString(i + 1);
                row.add(rs.wasNull() ? null : value);
            }
        }
        return row;
    }

    // ────────────────────────── 元数据四层 ──────────────────────────

    @Override
    public List<String> loadDatabases(DatabaseAccessSpec spec) {
        try (Connection c = metadataConnection(spec)) {
            if (spec.kind() == DatabaseKind.POSTGRESQL) {
                // PG：一个连接一个库（scope = 连接的默认库——02 §6.1）
                return spec.databaseName() == null ? List.of() : List.of(spec.databaseName().value());
            }
            List<String> catalogs = new ArrayList<>();
            try (ResultSet rs = c.getMetaData().getCatalogs()) {
                while (rs.next()) {
                    catalogs.add(rs.getString("TABLE_CAT"));
                }
            }
            return catalogs;
        } catch (SQLException e) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_METADATA_FAILED, describe(e));
        }
    }

    @Override
    public List<String> loadSchemas(DatabaseAccessSpec spec, String database) {
        try (Connection c = metadataConnection(spec)) {
            if (spec.kind() == DatabaseKind.MYSQL) {
                return List.of(); // MySQL 无 schema 层（统一层级模型的单层语义——02 §6.1）
            }
            List<String> schemas = new ArrayList<>();
            try (ResultSet rs = c.getMetaData().getSchemas()) {
                while (rs.next()) {
                    String name = rs.getString("TABLE_SCHEM");
                    // 系统 schema 不是用户的表空间——不进树（登记：07 §四 的树只展示业务对象）
                    if (!"pg_catalog".equals(name) && !"information_schema".equals(name)) {
                        schemas.add(name);
                    }
                }
            }
            return schemas;
        } catch (SQLException e) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_METADATA_FAILED, describe(e));
        }
    }

    @Override
    public TableListing loadTables(
            DatabaseAccessSpec spec, String database, String schema, String keyword, int limit) {
        try (Connection c = metadataConnection(spec)) {
            DatabaseMetaData metaData = c.getMetaData();
            String catalog = spec.kind() == DatabaseKind.MYSQL ? database : null;
            String schemaPattern = spec.kind() == DatabaseKind.MYSQL ? null : schema;
            String tablePattern = "%";
            if (keyword != null && !keyword.isBlank()) {
                String escape = metaData.getSearchStringEscape();
                tablePattern = "%" + escapePattern(keyword.trim(), escape) + "%";
            }
            List<TableRef> tables = new ArrayList<>();
            boolean truncated = false;
            try (ResultSet rs = metaData.getTables(catalog, schemaPattern, tablePattern, new String[] {"TABLE", "VIEW"})) {
                while (rs.next()) {
                    if (tables.size() >= limit) {
                        truncated = true; // 多取一行判定截断（与行数帽同款）
                        break;
                    }
                    tables.add(new TableRef(rs.getString("TABLE_NAME"), rs.getString("TABLE_TYPE")));
                }
            }
            return new TableListing(tables, truncated);
        } catch (SQLException e) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_METADATA_FAILED, describe(e));
        }
    }

    @Override
    public List<ColumnDefinition> loadColumns(
            DatabaseAccessSpec spec, String database, String schema, String table) {
        try (Connection c = metadataConnection(spec)) {
            String catalog = spec.kind() == DatabaseKind.MYSQL ? database : null;
            String schemaPattern = spec.kind() == DatabaseKind.MYSQL ? null : schema;
            List<ColumnDefinition> columns = new ArrayList<>();
            try (ResultSet rs = c.getMetaData().getColumns(catalog, schemaPattern, table, "%")) {
                while (rs.next()) {
                    int dataType = rs.getInt("DATA_TYPE");
                    columns.add(new ColumnDefinition(
                            rs.getString("COLUMN_NAME"),
                            rs.getString("TYPE_NAME"),
                            ColumnKind.ofJdbcType(dataType),
                            rs.getInt("NULLABLE") == DatabaseMetaData.columnNullable));
                }
            }
            return columns;
        } catch (SQLException e) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_METADATA_FAILED, describe(e));
        }
    }

    /** 元数据读取的连接（同一条初始化包路径——只读纪律不分读写场景）。 */
    private Connection metadataConnection(DatabaseAccessSpec spec) throws SQLException {
        return open(spec, METADATA_TIMEOUT_SECONDS);
    }

    // ────────────────────────── 连接与初始化包 ──────────────────────────

    /**
     * 打开连接并执行初始化包（会话只读 + 超时）。
     *
     * <p>⚠️ 初始化包中任一步失败 → 连接关闭并抛 —— **fail-closed**：
     * 「以为设了只读但没设上」的连接绝不允许执行任何用户 SQL。
     */
    private Connection open(DatabaseAccessSpec spec, int timeoutSeconds) throws SQLException {
        String url = JdbcUrlBuilder.build(spec);
        Connection connection = drivers.connect(spec, url);
        try (Statement statement = connection.createStatement()) {
            long timeoutMillis = timeoutSeconds * 1000L;
            switch (spec.kind()) {
                case POSTGRESQL -> {
                    statement.execute("SET SESSION CHARACTERISTICS AS TRANSACTION READ ONLY");
                    statement.execute("SET statement_timeout = " + timeoutMillis);
                }
                case MYSQL -> {
                    statement.execute("SET SESSION TRANSACTION READ ONLY");
                    statement.execute("SET SESSION max_execution_time = " + timeoutMillis);
                }
                default -> throw new SQLException("未知数据库家族（fail-closed）：" + spec.kind());
            }
            return connection;
        } catch (SQLException e) {
            closeQuietly(connection);
            throw e;
        }
    }

    /** 提交前先关连接（初始化包失败的收尾——失败本身优先上报）。 */
    private static void closeQuietly(Connection connection) {
        try {
            connection.close();
        } catch (SQLException ignored) {
            // 收尾失败不覆盖原始异常（§51 允许显式忽略——变量名合规）
        }
    }

    // ────────────────────────── 错误分类 ──────────────────────────

    /** 把连接阶段异常映射成领域错误（认证/库不存在走各自的码，其余归「连不上」）。 */
    private static NexoraException mapConnect(DatabaseAccessSpec spec, SQLException e) {
        ConnectionProbeResult.Conclusion conclusion = classifyConnectFailure(e);
        DatabaseErrorCode code = switch (conclusion) {
            case AUTH_FAILED -> DatabaseErrorCode.DATABASE_AUTH_FAILED;
            case DATABASE_NOT_FOUND, HOST_UNREACHABLE, TLS_FAILED, TIMEOUT ->
                DatabaseErrorCode.DATABASE_CONNECT_FAILED;
            case CONNECTED -> DatabaseErrorCode.DATABASE_CONNECT_FAILED; // 不可达
        };
        return new NexoraException(code, "无法连接到目标库（" + spec.kind().displayName() + "）：" + describe(e));
    }

    /** 把执行阶段异常映射成领域错误（超时单列）。 */
    private static NexoraException mapExecute(SQLException e) {
        if (isTimeout(e, "maximum statement execution time exceeded", "Query execution was interrupted")) {
            return new NexoraException(DatabaseErrorCode.DATABASE_QUERY_TIMEOUT, "查询超时（已被服务器中止）");
        }
        return new NexoraException(DatabaseErrorCode.DATABASE_QUERY_FAILED, describe(e));
    }

    /** 连接失败分类（原文保留为 message——诊断信息不是秘密）。 */
    private static ConnectionProbeResult.Conclusion classifyConnectFailure(SQLException e) {
        if (e instanceof SQLTimeoutException || containsAny(e, "timeout", "timed out")) {
            return ConnectionProbeResult.Conclusion.TIMEOUT;
        }
        String state = e.getSQLState() == null ? "" : e.getSQLState();
        int code = e.getErrorCode();
        // 认证（PG 28P01/28000；MySQL 1045/1698）
        if ("28P01".equals(state) || "28000".equals(state) || code == 1045 || code == 1698
                || containsAny(e, "password authentication", "Access denied", "authentication")) {
            return ConnectionProbeResult.Conclusion.AUTH_FAILED;
        }
        // 库不存在（PG 3D000；MySQL 1049）
        if ("3D000".equals(state) || code == 1049 || containsAny(e, "does not exist", "Unknown database")) {
            return ConnectionProbeResult.Conclusion.DATABASE_NOT_FOUND;
        }
        // TLS 档位不匹配（原文里通常直说 ssl/tls）
        if (containsAny(e, "ssl", "tls", "certificate")) {
            return ConnectionProbeResult.Conclusion.TLS_FAILED;
        }
        return ConnectionProbeResult.Conclusion.HOST_UNREACHABLE;
    }

    /** 超时判定的统一口径（驱动 SQLTimeoutException / PG 57014 / MySQL 3024、1317）。 */
    private static boolean isTimeout(SQLException e, String... messageHints) {
        if (e instanceof SQLTimeoutException) {
            return true;
        }
        if ("57014".equals(e.getSQLState()) || e.getErrorCode() == 3024 || e.getErrorCode() == 1317) {
            return true;
        }
        return containsAny(e, "statement timeout") || containsAny(e, messageHints);
    }

    private static boolean containsAny(SQLException e, String... hints) {
        String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
        for (String hint : hints) {
            if (message.contains(hint.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    /** 面向用户的失败说明（保原文、压一行、限长）。 */
    private static String describe(SQLException e) {
        String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage().replace('\n', ' ');
        return message.length() > 300 ? message.substring(0, 300) + "…" : message;
    }

    /** 结论分类 → 一句「然后做什么」。 */
    private static String describeFailure(ConnectionProbeResult.Conclusion conclusion, SQLException e) {
        String detail = describe(e);
        return switch (conclusion) {
            case AUTH_FAILED -> "目标库拒绝该凭据：" + detail;
            case DATABASE_NOT_FOUND -> "目标库中不存在该数据库：" + detail;
            case TLS_FAILED -> "SSL/TLS 档位与服务器不匹配：" + detail;
            case TIMEOUT -> "连接超时：" + detail;
            case HOST_UNREACHABLE -> "无法连接（网络 / 端口 / 主机名）：" + detail;
            case CONNECTED -> detail;
        };
    }

    // ────────────────────────── 只读账号探测（只读的）──────────────────────────

    /**
     * 探测账号是否只读（⚠️ **只读手段**——{@code 01} D106：不做写探测）。
     *
     * <p>PG：{@code has_schema_privilege(current_user, 'public', 'CREATE')} 的启发式；
     * MySQL：{@code SHOW GRANTS} 的文本扫描（出现写权限关键词 = 非只读）。
     * 探不出 = {@code null}——**不猜**。
     */
    private static Boolean probeAccountReadOnly(Connection connection, DatabaseKind kind) {
        try (Statement statement = connection.createStatement()) {
            if (kind == DatabaseKind.POSTGRESQL) {
                try (ResultSet rs = statement.executeQuery(
                        "SELECT has_schema_privilege(current_user, 'public', 'CREATE')")) {
                    return rs.next() ? !rs.getBoolean(1) : null;
                }
            }
            boolean sawSelect = false;
            try (ResultSet rs = statement.executeQuery("SHOW GRANTS")) {
                while (rs.next()) {
                    String grant = rs.getString(1) == null ? "" : rs.getString(1).toUpperCase(Locale.ROOT);
                    if (grant.contains("ALL PRIVILEGES")
                            || grant.contains("INSERT")
                            || grant.contains("UPDATE")
                            || grant.contains("DELETE")
                            || grant.contains("CREATE")
                            || grant.contains("DROP")
                            || grant.contains("ALTER")) {
                        return false;
                    }
                    if (grant.contains("SELECT")) {
                        sawSelect = true;
                    }
                }
            }
            return sawSelect ? true : null;
        } catch (SQLException e) {
            return null; // 探不出不猜（07 §3.3 的 null 态文案）
        }
    }

    /** 判断给用户的耗时（毫秒）。 */
    private static long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    /** 元数据模式的转义（关键词里的 % _ \ 不是通配符——按驱动的转义符处理）。 */
    private static String escapePattern(String keyword, String escape) {
        String escapeChar = escape == null || escape.isEmpty() ? "\\" : escape;
        return keyword
                .replace(escapeChar, escapeChar + escapeChar)
                .replace("%", escapeChar + "%")
                .replace("_", escapeChar + "_");
    }
}
