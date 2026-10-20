package com.nexora.report.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.report.application.DatasetCommandService;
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
 * 数据集端点（{@code 04} §2.1 的 6 条）。
 *
 * <h2>⚠️ 校验用 {@code report:run}（不是 {@code manage}）</h2>
 * <p>它**真的连库**（{@code MEMORY.md} 4.9：校验是执行动作）。
 * 没有 {@code run} 的人能改 SQL 但不能验证 —— 前端不渲染那个按钮（{@code 07} §2.1）。
 */
@Tag(name = "报表数据集", description = "只读 SQL + 参数 + 列快照")
@RestController
@RequestMapping("/api/v1/report/datasets")
public class ReportDatasetController {

    private final ReportQueryService queryService;

    private final DatasetCommandService commandService;

    private final ReportDataService dataService;

    /**
     * 构造。
     *
     * @param queryService   读服务
     * @param commandService 写服务
     * @param dataService    取数（校验）
     */
    public ReportDatasetController(
            ReportQueryService queryService,
            DatasetCommandService commandService,
            ReportDataService dataService) {
        this.queryService = queryService;
        this.commandService = commandService;
        this.dataService = dataService;
    }

    /**
     * 分页（端点 1）。
     *
     * @param q        名字模糊
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页
     */
    @GetMapping
    @RequiresPermission("report:view")
    @Operation(summary = "数据集列表（含引用它的图表数）")
    public Result<PageResult<ReportViews.DatasetView>> list(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return Result.success(queryService.pageDatasets(
                TenantContext.requireId(), q, page, pageSize));
    }

    /**
     * 新建（端点 2 —— 201）。
     *
     * @param request 请求
     * @return 数据集
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("report:manage")
    @Operation(summary = "新建数据集（⚠️ 高危：定义取什么数）")
    public Result<ReportViews.DatasetView> create(@RequestBody ReportRequests.SaveDataset request) {
        return Result.success(commandService.create(
                TenantContext.requireId(), request, Instant.now()));
    }

    /**
     * 详情（端点 3）。
     *
     * @param id 标识
     * @return 数据集（含 SQL 正文）
     */
    @GetMapping("/{id}")
    @RequiresPermission("report:view")
    @Operation(summary = "数据集详情（⚠️ 含 SQL 正文 —— view 可见，但执行需要 run）")
    public Result<ReportViews.DatasetView> detail(@PathVariable long id) {
        return Result.success(queryService.dataset(TenantContext.requireId(), id));
    }

    /**
     * 修改（端点 4）。
     *
     * @param id      标识
     * @param request 请求（`version` 必填）
     * @return 数据集
     */
    @PatchMapping("/{id}")
    @RequiresPermission("report:manage")
    @Operation(summary = "修改数据集（⚠️ 改 SQL 会清空列快照，引用它的图表需重新校验）")
    public Result<ReportViews.DatasetView> update(
            @PathVariable long id, @RequestBody ReportRequests.UpdateDataset request) {
        return Result.success(commandService.update(
                TenantContext.requireId(), id, request, Instant.now()));
    }

    /**
     * 软删（端点 5）。
     *
     * @param id        标识
     * @param confirmed 二次确认
     */
    @DeleteMapping("/{id}")
    @RequiresPermission("report:manage")
    @Operation(summary = "删除数据集（⚠️ 有图表引用时 409）")
    public Result<Void> delete(
            @PathVariable long id, @RequestParam(required = false) Boolean confirmed) {
        commandService.delete(TenantContext.requireId(), id, confirmed, Instant.now());
        return Result.success(null);
    }

    /**
     * 校验（端点 6 —— 试跑 1 行并记列快照）。
     *
     * @param id      标识
     * @param request 参数取值（可空）
     * @return 校验结果
     */
    @PostMapping("/{id}/validate")
    @RequiresPermission("report:run")
    @Operation(summary = "校验数据集（⚠️ 会真的连库试跑；需要 report:run）")
    public Result<ReportViews.DatasetValidationView> validate(
            @PathVariable long id,
            @RequestBody(required = false) ReportRequests.RunParameters request) {
        Map<String, String> params = request == null ? Map.of() : request.params();
        return Result.success(dataService.validate(
                TenantContext.requireId(), id, params, Instant.now()));
    }
}
