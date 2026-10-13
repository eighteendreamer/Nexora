package com.nexora.database.application;

import com.nexora.database.domain.model.QueryHistoryEntry;
import com.nexora.database.domain.model.QueryHistoryStatus;
import com.nexora.database.domain.repository.QueryHistoryRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 查询历史查询（{@code 04} 端点 12）。
 *
 * <p>⚠️ 历史是<strong>只读</strong>的（append-only —— 仓储没有修改路径）：
 * 本服务只有分页查询一种动作，{@code status} 五态过滤（成功/截断/超时/被拒/失败）。
 * {@code sqlText} 完整返回（产品选择 {@code 00} D9）；{@code REJECTED} 行的
 * {@code violationRule} 必非空、计数列必空（库层双向 CHECK 保证）。
 */
@Component("databaseQueryHistoryQueryService")
public class QueryHistoryQueryService {

    /** 每页条数上限（照 M13 的 {@code MAX_PAGE_SIZE}）。 */
    public static final int MAX_PAGE_SIZE = 100;

    private final QueryHistoryRepository historyRepository;

    /**
     * 构造。
     *
     * @param historyRepository 历史仓储
     */
    public QueryHistoryQueryService(QueryHistoryRepository historyRepository) {
        this.historyRepository = historyRepository;
    }

    /**
     * 分页列表（过滤器全部可空 = 不过滤）。
     *
     * @param tenantId     租户
     * @param connectionId 连接过滤（可空）
     * @param status       状态过滤（可空）
     * @param from         时间下界（含，可空）
     * @param to           时间上界（含，可空）
     * @param page         页码（从 1 开始；非法值夹到 1）
     * @param pageSize     每页条数（夹到 [1, {@value #MAX_PAGE_SIZE}]）
     * @return 分页结果
     */
    public HistoryPage page(
            long tenantId,
            Long connectionId,
            QueryHistoryStatus status,
            Instant from,
            Instant to,
            int page,
            int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(MAX_PAGE_SIZE, pageSize));
        long total = historyRepository.count(tenantId, connectionId, status, from, to);
        List<QueryHistoryEntry> records = historyRepository.findPage(
                tenantId, connectionId, status, from, to, (safePage - 1) * safeSize, safeSize);
        return new HistoryPage(records, safePage, safeSize, total);
    }

    /**
     * 历史分页切片。
     *
     * @param records  当前页
     * @param page     页码
     * @param pageSize 每页条数
     * @param total    总数
     */
    public record HistoryPage(List<QueryHistoryEntry> records, int page, int pageSize, long total) {
    }
}
