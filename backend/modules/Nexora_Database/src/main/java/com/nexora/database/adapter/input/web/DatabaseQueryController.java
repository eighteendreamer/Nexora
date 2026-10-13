package com.nexora.database.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.database.adapter.input.web.dto.ExecuteQueryRequest;
import com.nexora.database.adapter.input.web.dto.LimitsResponse;
import com.nexora.database.adapter.input.web.dto.QueryResponse;
import com.nexora.database.application.QueryExecutionService;
import com.nexora.database.infrastructure.DatabaseSettings;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 查询执行与限额（{@code 04} §2.3 的端点 10 / 11 —— 本模块最核心的两个端点）。
 *
 * <h2>⚠️ 执行<u>不要</u> {@code confirmed}（{@code 04} §2.4 的三层判据）</h2>
 * <p>对<strong>已确认配置</strong>的高频只读动作：治理在权限点
 * （{@code database:query:execute}，<strong>仍标 highRisk</strong>——审计与警示口径）
 * + 审计（每次执行一条）+ 限额（§62）——不靠二次确认（M13 {@code collect} 先例）。
 *
 * <h2>⚠️ 限额端点（端点 11）：前端<u>不硬编码</u></h2>
 * <p>四个值都从当前租户配置读（M04 租户覆盖 → 平台默认 → 代码缺省）——
 * 照 M13 端点 9 的手法。
 */
@Tag(name = "数据库查询", description = "只读 SQL 执行 + 有效限额")
@RestController
@RequestMapping("/api/v1/database")
public class DatabaseQueryController {

    private final QueryExecutionService executionService;

    private final DatabaseSettings settings;

    /**
     * 构造。
     *
     * @param executionService 执行链唯一编排点
     * @param settings         配置读取（limits 端点的唯一数据源）
     */
    public DatabaseQueryController(QueryExecutionService executionService, DatabaseSettings settings) {
        this.executionService = executionService;
        this.settings = settings;
    }

    /**
     * 执行只读 SQL（端点 10）。
     *
     * @param request 请求（connectionId + SQL）
     * @return 结果信封（成功 / 截断同 200；失败走异常 → 400/404/409/502/504）
     */
    @PostMapping("/query")
    @RequiresPermission("database:query:execute")
    @Operation(summary = "执行只读 SQL（⚠️ 高危能力：可读该连接可达的任意数据）")
    public Result<QueryResponse> execute(@Valid @RequestBody ExecuteQueryRequest request) {
        return Result.success(QueryResponse.from(executionService.execute(
                TenantContext.requireId(), request.toCommand(), Instant.now())));
    }

    /**
     * 有效限额（端点 11）。
     *
     * @return 四个限额值
     */
    @GetMapping("/limits")
    @RequiresPermission("database:connection:view")
    @Operation(summary = "只读的有效限额（前端不硬编码）")
    public Result<LimitsResponse> limits() {
        long tenantId = TenantContext.requireId();
        return Result.success(LimitsResponse.of(
                settings.maxRows(tenantId),
                settings.timeoutSeconds(tenantId),
                settings.maxResultMb(tenantId),
                settings.historyRetentionDays(tenantId)));
    }
}
