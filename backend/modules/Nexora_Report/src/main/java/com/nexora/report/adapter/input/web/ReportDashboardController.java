package com.nexora.report.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.report.application.DashboardCommandService;
import com.nexora.report.application.ReportDataService;
import com.nexora.report.application.ReportQueryService;
import com.nexora.report.application.ReportViews;
import com.nexora.report.application.command.ReportRequests;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 看板端点（{@code 04} §2.3 的 6 条）。
 *
 * <p>⚠️ 看板渲染**单图失败不拖垮整块**（{@code 04} §3.3）——
 * 一个图表的列被改名，不该让整块看板变成错误页。
 */
@Tag(name = "报表看板", description = "12 列网格布局 + 多图渲染")
@RestController
@RequestMapping("/api/v1/report/dashboards")
public class ReportDashboardController {

    private final ReportQueryService queryService;

    private final DashboardCommandService commandService;

    private final ReportDataService dataService;

    /**
     * 构造。
     *
     * @param queryService   读服务
     * @param commandService 写服务
     * @param dataService    取数
     */
    public ReportDashboardController(
            ReportQueryService queryService,
            DashboardCommandService commandService,
            ReportDataService dataService) {
        this.queryService = queryService;
        this.commandService = commandService;
        this.dataService = dataService;
    }

    /**
     * 分页（端点 14）。
     *
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页
     */
    @GetMapping
    @RequiresPermission("report:view")
    @Operation(summary = "看板列表")
    public Result<PageResult<ReportViews.DashboardView>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return Result.success(queryService.pageDashboards(TenantContext.requireId(), page, pageSize));
    }

    /**
     * 新建（端点 15 —— 201）。
     *
     * @param request 请求
     * @return 看板
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("report:manage")
    @Operation(summary = "新建看板")
    public Result<ReportViews.DashboardView> create(
            @RequestBody ReportRequests.SaveDashboard request) {
        return Result.success(commandService.create(
                TenantContext.requireId(), request, Instant.now()));
    }

    /**
     * 详情（端点 16）。
     *
     * @param id 标识
     * @return 看板
     */
    @GetMapping("/{id}")
    @RequiresPermission("report:view")
    @Operation(summary = "看板详情（含布局）")
    public Result<ReportViews.DashboardView> detail(@PathVariable long id) {
        return Result.success(queryService.dashboard(TenantContext.requireId(), id));
    }

    /**
     * 修改（端点 17 —— ⚠️ 布局整体替换）。
     *
     * @param id      标识
     * @param request 请求
     * @return 看板
     */
    @PatchMapping("/{id}")
    @RequiresPermission("report:manage")
    @Operation(summary = "修改看板（⚠️ items 是整体替换：删掉一项 = 它不在列表里）")
    public Result<ReportViews.DashboardView> update(
            @PathVariable long id, @RequestBody ReportRequests.UpdateDashboard request) {
        return Result.success(commandService.update(
                TenantContext.requireId(), id, request, Instant.now()));
    }

    /**
     * 软删（端点 18）。
     *
     * @param id        标识
     * @param confirmed 二次确认
     */
    @DeleteMapping("/{id}")
    @RequiresPermission("report:manage")
    @Operation(summary = "删除看板")
    public Result<Void> delete(
            @PathVariable long id, @RequestParam(required = false) Boolean confirmed) {
        commandService.delete(TenantContext.requireId(), id, confirmed, Instant.now());
        return Result.success(null);
    }

    /**
     * 渲染（端点 19）。
     *
     * @param id     标识
     * @param params 参数取值（可空）
     * @return 各图结果（单图失败 `ok=false`）
     */
    @PostMapping("/{id}/data")
    @RequiresPermission("report:run")
    @Operation(summary = "渲染看板（⚠️ 单图失败不拖垮整块）")
    public Result<ReportViews.DashboardDataView> data(
            @PathVariable long id,
            @RequestBody(required = false) ReportRequests.RunParameters params) {
        return Result.success(dataService.renderDashboard(
                TenantContext.requireId(), id, params == null ? Map.of() : params.params()));
    }
}
