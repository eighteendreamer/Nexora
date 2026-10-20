package com.nexora.report.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.api.DatabaseQueryFacade;
import com.nexora.database.api.QueryResultSnapshot;
import com.nexora.report.domain.ReportErrorCode;
import com.nexora.report.domain.model.ColumnMeta;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 本模块对 M17 的<b>唯一</b>收敛点（{@code 06} §四）。
 *
 * <h2>⚠️⚠️ 取数<b>没有第二条路</b></h2>
 * <p>只读闸门 / 超时 / 行数帽 / 查询历史全在 M17（{@code §62} 的限额在执行侧才有效）。
 * 本模块**不自己连库**、**不缓存连接**（{@code 01} D1803）。
 *
 * <h2>⚠️ M17 缺失 → 502（不是降级成空图）</h2>
 * <p>报表的全部价值是数据；拿不到数据时返回「空图表」等于**骗人**
 * （用户会以为「数据是 0」）。{@code MEMORY.md} 4.3：静默空图比失败更糟。
 *
 * <h2>⚠️ M17 的错误码原样透出</h2>
 * <p>{@code DATABASE_QUERY_TIMEOUT} / {@code DATABASE_QUERY_REJECTED} / {@code FORBIDDEN} 等
 * <b>不翻译</b>：同一件事不能有两个码（{@code MEMORY.md} 4.5）。
 */
@Component("reportDatabaseGateway")
public class DatabaseGateway {

    private final ObjectProvider<DatabaseQueryFacade> facadeProvider;

    /**
     * 构造。
     *
     * @param facadeProvider M17 门面（可选依赖 —— 缺失时 502）
     */
    public DatabaseGateway(ObjectProvider<DatabaseQueryFacade> facadeProvider) {
        this.facadeProvider = facadeProvider;
    }

    /**
     * 执行一次只读查询。
     *
     * @param tenantId     租户
     * @param connectionId M17 的连接
     * @param sql          成品 SQL（参数已替换）
     * @param maxRows      行数上限
     * @return 快照
     * @throws NexoraException M17 缺失（502）/ 连接不存在（404）/ M17 自己的错误（原样）
     */
    public QueryResultSnapshot execute(
            long tenantId, long connectionId, String sql, int maxRows) {
        DatabaseQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_DATABASE_UNAVAILABLE,
                    "取数需要数据库模块（平台缺少 Nexora_Database，请联系平台管理员）");
        }
        return facade.execute(tenantId, connectionId, sql, maxRows)
                .orElseThrow(() -> new NexoraException(
                        ReportErrorCode.REPORT_CONNECTION_NOT_FOUND,
                        "数据库连接不存在或不属于本租户（connectionId=" + connectionId + "）"));
    }

    /**
     * 把 M17 的列元数据转成本模块的列（{@code kind} 是字符串，不引 M17 的枚举）。
     *
     * @param snapshot 快照
     * @return 列
     */
    public static List<ColumnMeta> columnsOf(QueryResultSnapshot snapshot) {
        List<ColumnMeta> columns = new ArrayList<>(snapshot.columns().size());
        for (QueryResultSnapshot.Column column : snapshot.columns()) {
            columns.add(new ColumnMeta(column.name(), column.typeName(), column.kind()));
        }
        return List.copyOf(columns);
    }
}
