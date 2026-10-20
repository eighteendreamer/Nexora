package com.nexora.report.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.report.application.ChartCommandService;
import com.nexora.report.application.ReportDataService;
import com.nexora.report.application.ReportQueryService;
import com.nexora.report.application.ReportViews;
import com.nexora.report.application.command.ReportRequests;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
 * 图表端点（{@code 04} §2.2 的 7 条）。
 *
 * <h2>⚠️ 渲染 / 导出不要 428</h2>
 * <p>它们是**读**动作（不改状态）；确认位放在「建 / 改 / 删」上（{@code 04} §一）。
 */
@Tag(name = "报表图表", description = "数据集 + 维度 + 度量 + 8 种类型")
@RestController
@RequestMapping("/api/v1/report/charts")
public class ReportChartController {

    private final ReportQueryService queryService;

    private final ChartCommandService commandService;

    private final ReportDataService dataService;

    /**
     * 构造。
     *
     * @param queryService   读服务
     * @param commandService 写服务
     * @param dataService    取数 / 导出
     */
    public ReportChartController(
            ReportQueryService queryService,
            ChartCommandService commandService,
            ReportDataService dataService) {
        this.queryService = queryService;
        this.commandService = commandService;
        this.dataService = dataService;
    }

    /**
     * 分页（端点 7）。
     *
     * @param datasetId 数据集（可空）
     * @param page      页码
     * @param pageSize  每页条数
     * @return 分页
     */
    @GetMapping
    @RequiresPermission("report:view")
    @Operation(summary = "图表列表（含数据集名）")
    public Result<PageResult<ReportViews.ChartView>> list(
            @RequestParam(required = false) Long datasetId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return Result.success(queryService.pageCharts(
                TenantContext.requireId(), datasetId, page, pageSize));
    }

    /**
     * 新建（端点 8 —— 201）。
     *
     * @param request 请求
     * @return 图表
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("report:manage")
    @Operation(summary = "新建图表（⚠️ 高危：改聚合口径 = 改全组看到的数）")
    public Result<ReportViews.ChartView> create(@RequestBody ReportRequests.SaveChart request) {
        return Result.success(commandService.create(
                TenantContext.requireId(), request, Instant.now()));
    }

    /**
     * 详情（端点 9）。
     *
     * @param id 标识
     * @return 图表
     */
    @GetMapping("/{id}")
    @RequiresPermission("report:view")
    @Operation(summary = "图表详情")
    public Result<ReportViews.ChartView> detail(@PathVariable long id) {
        return Result.success(queryService.chart(TenantContext.requireId(), id));
    }

    /**
     * 修改（端点 10）。
     *
     * @param id      标识
     * @param request 请求
     * @return 图表
     */
    @PatchMapping("/{id}")
    @RequiresPermission("report:manage")
    @Operation(summary = "修改图表（含重配类型 / 维度 / 度量）")
    public Result<ReportViews.ChartView> update(
            @PathVariable long id, @RequestBody ReportRequests.UpdateChart request) {
        return Result.success(commandService.update(
                TenantContext.requireId(), id, request, Instant.now()));
    }

    /**
     * 软删（端点 11）。
     *
     * @param id        标识
     * @param confirmed 二次确认
     */
    @DeleteMapping("/{id}")
    @RequiresPermission("report:manage")
    @Operation(summary = "删除图表（⚠️ 看板里会显示为「图表已删除」）")
    public Result<Void> delete(
            @PathVariable long id, @RequestParam(required = false) Boolean confirmed) {
        commandService.delete(TenantContext.requireId(), id, confirmed, Instant.now());
        return Result.success(null);
    }

    /**
     * 渲染（端点 12）。
     *
     * @param id     标识
     * @param params 参数取值（可空）
     * @return 数据
     */
    @PostMapping("/{id}/data")
    @RequiresPermission("report:run")
    @Operation(summary = "渲染图表（⚠️ 需要 report:run；服务端聚合）")
    public Result<ReportViews.ChartDataView> data(
            @PathVariable long id,
            @RequestBody(required = false) ReportRequests.RunParameters params) {
        return Result.success(dataService.render(
                TenantContext.requireId(), id, params == null ? Map.of() : params.params()));
    }

    /**
     * 导出 CSV（端点 13）。
     *
     * @param id     标识
     * @param params 参数取值（可空）
     * @return CSV 文件
     */
    @PostMapping("/{id}/export.csv")
    @RequiresPermission("report:export")
    @Operation(summary = "导出 CSV（⚠️ 数据外带，写审计；含 BOM 与公式注入防护）")
    public ResponseEntity<byte[]> export(
            @PathVariable long id,
            @RequestBody(required = false) ReportRequests.RunParameters params) {
        long tenantId = TenantContext.requireId();
        String csv = dataService.exportCsv(
                tenantId, id, params == null ? Map.of() : params.params());
        String fileName = dataService.exportFileName(id);
        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(fileName, StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }
}
