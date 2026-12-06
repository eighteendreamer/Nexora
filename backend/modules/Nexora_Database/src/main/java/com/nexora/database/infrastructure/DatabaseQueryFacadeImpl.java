package com.nexora.database.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.api.DatabaseQueryFacade;
import com.nexora.database.api.QueryResultSnapshot;
import com.nexora.database.application.QueryExecutionService;
import com.nexora.database.application.SchemaQueryService;
import com.nexora.database.application.command.ExecuteQueryCommand;
import com.nexora.database.domain.DatabaseErrorCode;
import com.nexora.database.domain.model.ColumnDefinition;
import com.nexora.database.domain.model.TableListing;
import com.nexora.database.domain.model.TableRef;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * {@link DatabaseQueryFacade} 的唯一实现（在<strong>基础设施层</strong> —— 与 M10
 * {@code ServerExecutionFacadeImpl} / M13 {@code LogQueryFacadeImpl} 同一位置）。
 *
 * <p>⚠️ 它只是<strong>薄委托</strong>：把门面参数翻译成 {@code QueryExecutionService} /
 * {@code SchemaQueryService} 的调用、再把结果裁成跨模块快照。不做任何重复判定。
 */
@Component("databaseQueryFacade")
public class DatabaseQueryFacadeImpl implements DatabaseQueryFacade {

    private static final Logger log = LoggerFactory.getLogger(DatabaseQueryFacadeImpl.class);

    private static final Set<String> SYSTEM_SCHEMAS = Set.of(
            "pg_catalog", "information_schema", "pg_toast", "mysql", "performance_schema", "sys");

    private final QueryExecutionService executionService;

    private final SchemaQueryService schemaQueryService;

    /**
     * 构造。
     *
     * @param executionService   执行链唯一编排点（D101）
     * @param schemaQueryService 元数据浏览服务
     */
    public DatabaseQueryFacadeImpl(
            QueryExecutionService executionService, SchemaQueryService schemaQueryService) {
        this.executionService = executionService;
        this.schemaQueryService = schemaQueryService;
    }

    @Override
    public Optional<QueryResultSnapshot> execute(
            long tenantId, long connectionId, String sql, Integer maxRows) {
        try {
            QueryExecutionService.QueryResult result = executionService.execute(
                    tenantId, new ExecuteQueryCommand(connectionId, sql), Instant.now(), maxRows);
            return Optional.of(toSnapshot(result));
        } catch (NexoraException ex) {
            if (ex.getErrorCode() == DatabaseErrorCode.DATABASE_CONNECTION_NOT_FOUND) {
                return Optional.empty();
            }
            throw ex;
        }
    }

    @Override
    public Optional<String> describeSchema(
            long tenantId, long connectionId, int maxTables, int maxChars) {
        int safeTables = Math.max(1, Math.min(maxTables, 60));
        int safeChars = Math.max(256, Math.min(maxChars, 16_000));
        try {
            List<String> rawSchemas = schemaQueryService.schemas(tenantId, connectionId, null);
            List<String> schemas = new ArrayList<>();
            for (String schema : rawSchemas) {
                if (schema != null && !SYSTEM_SCHEMAS.contains(schema.toLowerCase())) {
                    schemas.add(schema);
                }
            }
            if (schemas.isEmpty()) {
                schemas.add(null);
            }

            StringBuilder summary = new StringBuilder();
            int collected = 0;
            for (String schema : schemas) {
                if (collected >= safeTables || summary.length() >= safeChars) {
                    break;
                }
                TableListing listing = schemaQueryService.tables(
                        tenantId, connectionId, null, schema, null, safeTables - collected);
                for (TableRef table : listing.tables()) {
                    if (collected >= safeTables || summary.length() >= safeChars) {
                        break;
                    }
                    List<ColumnDefinition> cols = schemaQueryService.columns(
                            tenantId, connectionId, null, schema, table.name());
                    String line = formatTableLine(schema, table.name(), cols);
                    if (summary.length() + line.length() + 1 > safeChars) {
                        break;
                    }
                    if (!summary.isEmpty()) {
                        summary.append('\n');
                    }
                    summary.append(line);
                    collected++;
                }
            }
            return summary.isEmpty() ? Optional.empty() : Optional.of(summary.toString());
        } catch (NexoraException | IllegalStateException ex) {
            log.warn("读取数据库连接 #{} 表结构摘要失败（tenant={}），将降级为无 Schema 上下文：{}",
                    connectionId, tenantId, ex.getMessage());
            return Optional.empty();
        }
    }

    private static String formatTableLine(
            String schema, String tableName, List<ColumnDefinition> columns) {
        String prefix = (schema == null || schema.isBlank()) ? tableName : schema + "." + tableName;
        StringBuilder sb = new StringBuilder(prefix).append('(');
        for (int i = 0; i < columns.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            ColumnDefinition col = columns.get(i);
            sb.append(col.name()).append(' ').append(col.typeName());
        }
        sb.append(')');
        return sb.toString();
    }

    /**
     * 领域结果 → 跨模块快照。
     *
     * @param result 执行结果（历史 id + 结果信封）
     * @return 快照
     */
    private static QueryResultSnapshot toSnapshot(QueryExecutionService.QueryResult result) {
        return new QueryResultSnapshot(
                result.outcome().columns().stream()
                        .map(column -> new QueryResultSnapshot.Column(
                                column.name(), column.typeName(), column.kind().name()))
                        .toList(),
                result.outcome().rows(),
                result.outcome().rowCount(),
                result.outcome().truncated(),
                result.outcome().elapsedMillis(),
                result.historyId());
    }
}
