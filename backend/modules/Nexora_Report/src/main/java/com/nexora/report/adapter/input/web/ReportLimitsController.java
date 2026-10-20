package com.nexora.report.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.report.application.ReportQueryService;
import com.nexora.report.application.ReportViews;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 限额端点（{@code 04} §2.4 端点 20）。
 *
 * <p>⚠️ 存在的理由：**前端不要在界面上硬编码上限**（行数 / 分组 / 分页）。
 */
@Tag(name = "报表限额", description = "行数 / 分组 / 分页上限")
@RestController
@RequestMapping("/api/v1/report/limits")
public class ReportLimitsController {

    private final ReportQueryService queryService;

    /**
     * 构造。
     *
     * @param queryService 读服务
     */
    public ReportLimitsController(ReportQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 当前租户的限额。
     *
     * @return 限额
     */
    @GetMapping
    @RequiresPermission("report:view")
    @Operation(summary = "报表限额（前端表单不要硬编码）")
    public Result<ReportViews.LimitsView> limits() {
        return Result.success(queryService.limits(TenantContext.requireId()));
    }
}
