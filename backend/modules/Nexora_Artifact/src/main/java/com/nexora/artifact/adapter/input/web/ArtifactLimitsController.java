package com.nexora.artifact.adapter.input.web;

import com.nexora.artifact.adapter.input.web.dto.LimitsResponse;
import com.nexora.artifact.application.ArtifactQueryService;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 限额端点（{@code 04} §2.4 端点 12）。
 *
 * <p>⚠️ 存在的理由：<b>前端不要在界面上硬编码上限</b>（{@code 04} §2.4）。
 */
@Tag(name = "制品限额", description = "单文件大小 / 保留期 / 分页上限")
@RestController
@RequestMapping("/api/v1/artifact/limits")
public class ArtifactLimitsController {

    private final ArtifactQueryService queryService;

    /**
     * 构造。
     *
     * @param queryService 读服务
     */
    public ArtifactLimitsController(ArtifactQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 当前租户的限额。
     *
     * @return 限额
     */
    @GetMapping
    @RequiresPermission("artifact:view")
    @Operation(summary = "制品限额（前端表单不要硬编码）")
    public Result<LimitsResponse> limits() {
        return Result.success(
                LimitsResponse.from(queryService.limits(TenantContext.requireId())));
    }
}
