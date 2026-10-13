package com.nexora.database.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.api.DatabaseQueryFacade;
import com.nexora.database.api.QueryResultSnapshot;
import com.nexora.database.application.QueryExecutionService;
import com.nexora.database.application.command.ExecuteQueryCommand;
import com.nexora.database.domain.DatabaseErrorCode;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * {@link DatabaseQueryFacade} 的唯一实现（在<strong>基础设施层</strong> —— 与 M10
 * {@code ServerExecutionFacadeImpl} / M13 {@code LogQueryFacadeImpl} 同一位置）。
 *
 * <p>⚠️ 它只是<strong>薄委托</strong>：把门面参数翻译成 {@code QueryExecutionService} 的调用、
 * 再把结果裁成 {@link QueryResultSnapshot}。不做任何判定——校验/归属/限额/审计/历史
 * 全在服务层与领域（它「顺手再做一次」就会出现两份规则）。
 *
 * <p>⚠️ 唯一的「翻译」：{@code DATABASE_CONNECTION_NOT_FOUND} → {@link Optional#empty()}
 * —— 这是<strong>契约翻译</strong>（Web 层把它翻成 404，门面没有状态码，翻成「不存在」），
 * <strong>不是第二份判定</strong>：「不存在」的识别仍是服务层那一处。
 */
@Component("databaseQueryFacade")
public class DatabaseQueryFacadeImpl implements DatabaseQueryFacade {

    private final QueryExecutionService executionService;

    /**
     * 构造。
     *
     * @param executionService 执行链唯一编排点（D101）
     */
    public DatabaseQueryFacadeImpl(QueryExecutionService executionService) {
        this.executionService = executionService;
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
