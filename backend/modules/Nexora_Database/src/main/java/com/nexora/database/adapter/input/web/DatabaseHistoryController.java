package com.nexora.database.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.database.adapter.input.web.dto.HistoryRecordResponse;
import com.nexora.database.application.QueryHistoryQueryService;
import com.nexora.database.domain.model.QueryHistoryStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 查询历史端点（{@code 04} §2.5 的端点 12）。
 *
 * <p>⚠️ 历史是<strong>只读</strong>的（append-only —— 仓储没有修改路径）：
 * 没有「删除一条」「重跑一条」；保留期由后台清理任务按租户配置执行。
 * 权限归 {@code database:connection:view}（{@code 05} §1.4：能在能看到连接的人本来就能
 * 对同一连接执行任意查询——「限制看历史、不限制查数据」没有闭合意义）。
 */
@Tag(name = "数据库查询历史", description = "历史分页（五态过滤）")
@RestController
@RequestMapping("/api/v1/database/history")
public class DatabaseHistoryController {

    private final QueryHistoryQueryService historyQueryService;

    /**
     * 构造。
     *
     * @param historyQueryService 历史查询服务
     */
    public DatabaseHistoryController(QueryHistoryQueryService historyQueryService) {
        this.historyQueryService = historyQueryService;
    }

    /**
     * 历史分页（端点 12）。
     *
     * @param connectionId 连接过滤（可空）
     * @param status       状态过滤（可空；SUCCEEDED / TRUNCATED / TIMEOUT / REJECTED / FAILED）
     * @param from         时间下界（含，可空；ISO-8601）
     * @param to           时间上界（含，可空；ISO-8601）
     * @param page         页码（从 1 开始）
     * @param pageSize     每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("database:connection:view")
    @Operation(summary = "查询历史（分页 + 五态过滤；sqlText 完整返回）")
    public Result<PageResult<HistoryRecordResponse>> page(
            @RequestParam(required = false) Long connectionId,
            @RequestParam(required = false) QueryHistoryStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                    Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                    Instant to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        QueryHistoryQueryService.HistoryPage slice = historyQueryService.page(
                TenantContext.requireId(), connectionId, status, from, to, page, pageSize);
        return Result.success(PageResult.of(
                slice.records().stream().map(HistoryRecordResponse::from).toList(),
                slice.page(), slice.pageSize(), slice.total()));
    }
}
