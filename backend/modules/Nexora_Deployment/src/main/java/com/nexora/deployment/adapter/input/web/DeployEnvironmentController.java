package com.nexora.deployment.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.deployment.adapter.input.web.dto.EnvironmentResponse;
import com.nexora.deployment.adapter.input.web.dto.SaveEnvironmentRequest;
import com.nexora.deployment.adapter.input.web.dto.UpdateEnvironmentRequest;
import com.nexora.deployment.application.DeployEnvironmentCommandService;
import com.nexora.deployment.application.EnvironmentQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 部署环境端点（{@code 04} §2.1 的端点 1–3：列表 / 新建 / 修改）。
 *
 * <h2>⚠️ 没有 DELETE</h2>
 * <p>环境不可删（{@code 02} §2.3）：有历史发布引用，且「停用环境」会让
 * 「这条发布为什么不能再发」变得含糊。要「不再使用」就停用它下面的目标。
 *
 * <h2>⚠️ 列表<strong>不分页</strong></h2>
 * <p>环境是个位数（{@code 04} §一 的例外，与 {@code /ci/runners} 同款）——
 * 分页会让「环境下拉框」需要先请求一次才知道总数，而它本来就要全量。
 */
@Tag(name = "部署环境", description = "环境分组与审批策略")
@RestController
@RequestMapping("/api/v1/deployment/environments")
public class DeployEnvironmentController {

    private final EnvironmentQueryService queryService;

    private final DeployEnvironmentCommandService commandService;

    /**
     * 构造。
     *
     * @param queryService   读服务
     * @param commandService 写服务
     */
    public DeployEnvironmentController(
            EnvironmentQueryService queryService, DeployEnvironmentCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 环境列表（端点 1）。
     *
     * @return 环境列表（按名称排序，含目标数）
     */
    @GetMapping
    @RequiresPermission("deployment:view")
    @Operation(summary = "环境列表（不分页；含保护级别与目标数）")
    public Result<List<EnvironmentResponse>> list() {
        return Result.success(queryService.list(TenantContext.requireId()).stream()
                .map(EnvironmentResponse::from)
                .toList());
    }

    /**
     * 新建环境（端点 2 —— 201）。
     *
     * @param request 请求
     * @return 环境
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("deployment:config:manage")
    @Operation(summary = "新建环境（⚠️ 高危：定义审批策略）")
    public Result<EnvironmentResponse> create(@RequestBody SaveEnvironmentRequest request) {
        return Result.success(EnvironmentResponse.from(
                commandService.create(TenantContext.requireId(), request.toCommand(), Instant.now())));
    }

    /**
     * 修改环境（端点 3）。
     *
     * @param id      标识
     * @param request 请求（`version` 必填）
     * @return 环境
     */
    @PatchMapping("/{id}")
    @RequiresPermission("deployment:config:manage")
    @Operation(summary = "修改环境（⚠️ 高危：可关掉审批）")
    public Result<EnvironmentResponse> update(
            @PathVariable long id, @RequestBody UpdateEnvironmentRequest request) {
        return Result.success(EnvironmentResponse.from(commandService.update(
                TenantContext.requireId(), id, request.toCommand(), Instant.now())));
    }
}
