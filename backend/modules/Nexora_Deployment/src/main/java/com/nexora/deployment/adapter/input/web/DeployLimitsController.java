package com.nexora.deployment.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.deployment.adapter.input.web.dto.LimitsResponse;
import com.nexora.deployment.application.DeployLimitsQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 限额端点（{@code 04} §2.3 端点 18）。
 *
 * <p>⚠️ 权限点是 {@code deployment:view}（不是配置权限）：限额是**只读的展示信息**，
 * 而且表单要靠它渲染上下界 —— 不能改配置的人同样需要看到它
 * （否则他填的值会被后端 400，而界面说不出为什么）。
 */
@Tag(name = "部署限额", description = "前端渲染上下界用（不硬编码）")
@RestController
@RequestMapping("/api/v1/deployment/limits")
public class DeployLimitsController {

    private final DeployLimitsQueryService queryService;

    /**
     * 构造。
     *
     * @param queryService 限额查询
     */
    public DeployLimitsController(DeployLimitsQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 当前租户的限额。
     *
     * @return 限额
     */
    @GetMapping
    @RequiresPermission("deployment:view")
    @Operation(summary = "部署限额（输出上限 / 命令长度 / 健康检查参数）")
    public Result<LimitsResponse> limits() {
        return Result.success(LimitsResponse.from(queryService.view(TenantContext.requireId())));
    }
}
