package com.nexora.artifact.adapter.input.web;

import com.nexora.artifact.adapter.input.web.dto.RepositoryResponse;
import com.nexora.artifact.adapter.input.web.dto.SaveRepositoryRequest;
import com.nexora.artifact.adapter.input.web.dto.UpdateRepositoryRequest;
import com.nexora.artifact.application.ArtifactQueryService;
import com.nexora.artifact.application.ArtifactRepositoryCommandService;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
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
 * 制品仓库端点（{@code 04} §2.1 的端点 1–3）。
 *
 * <h2>⚠️ 没有 DELETE</h2>
 * <p>仓库不可删（{@code 02} §2.2 不变式 4）：有制品引用（{@code MEMORY.md} 4.14）。
 * 要「不再使用」就 {@code PATCH enabled=false} —— 停用后不能登记新制品，
 * 已登记的仍可读、可下载。
 *
 * <h2>⚠️ 列表<b>不分页</b></h2>
 * <p>仓库是个位数（{@code 04} §一 的例外，与 {@code /deployment/environments} 同款）：
 * 分页会让「仓库下拉框」要先请求一次才知道总数，而它本来就要全量。
 */
@Tag(name = "制品仓库", description = "仓库类型 / 保留期 / 启停")
@RestController
@RequestMapping("/api/v1/artifact/repositories")
public class ArtifactRepositoryController {

    private final ArtifactQueryService queryService;

    private final ArtifactRepositoryCommandService commandService;

    /**
     * 构造。
     *
     * @param queryService   读服务
     * @param commandService 写服务
     */
    public ArtifactRepositoryController(
            ArtifactQueryService queryService, ArtifactRepositoryCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 仓库列表（端点 1）。
     *
     * @return 仓库列表（含在用数与过期数）
     */
    @GetMapping
    @RequiresPermission("artifact:view")
    @Operation(summary = "仓库列表（不分页；含在用数与待清理数）")
    public Result<List<RepositoryResponse>> list() {
        return Result.success(queryService.listRepositories(TenantContext.requireId(), Instant.now())
                .stream()
                .map(RepositoryResponse::from)
                .toList());
    }

    /**
     * 新建仓库（端点 2 —— 201）。
     *
     * @param request 请求
     * @return 仓库
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("artifact:manage")
    @Operation(summary = "新建仓库（⚠️ 高危：保留期决定字节留多久）")
    public Result<RepositoryResponse> create(@RequestBody SaveRepositoryRequest request) {
        return Result.success(RepositoryResponse.from(commandService.create(
                TenantContext.requireId(), request.toCommand(), Instant.now())));
    }

    /**
     * 修改仓库（端点 3）。
     *
     * @param id      标识
     * @param request 请求（`version` 必填）
     * @return 仓库
     */
    @PatchMapping("/{id}")
    @RequiresPermission("artifact:manage")
    @Operation(summary = "修改仓库（⚠️ 高危：缩短保留期会让一批制品立刻待清理）")
    public Result<RepositoryResponse> update(
            @PathVariable long id, @RequestBody UpdateRepositoryRequest request) {
        return Result.success(RepositoryResponse.from(commandService.update(
                TenantContext.requireId(), id, request.toCommand(), Instant.now())));
    }
}
