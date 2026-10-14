package com.nexora.cicd.adapter.input.web;

import com.nexora.cicd.adapter.input.web.dto.RepositoryCreatedResponse;
import com.nexora.cicd.adapter.input.web.dto.RepositoryResponse;
import com.nexora.cicd.adapter.input.web.dto.SaveRepositoryRequest;
import com.nexora.cicd.adapter.input.web.dto.UpdateRepositoryRequest;
import com.nexora.cicd.adapter.input.web.dto.WebhookTokenResponse;
import com.nexora.cicd.application.RepositoryCommandService;
import com.nexora.cicd.application.RepositoryQueryService;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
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
 * 仓库端点（{@code 04} §2.1 的端点 1–5）。
 *
 * <h2>⚠️ 四个写端点全是 {@code ci:repository:manage} 且<strong>高危</strong>（{@code 05} §一）</h2>
 * <p>它决定「连哪个外部 Git + webhook token」（token 轮换 = 旧值立即失效）；
 * {@code confirmed} 的判定在服务层（缺 → 428）。
 */
@Tag(name = "CI/CD 仓库", description = "外部 Git 仓库的引用与 webhook token")
@RestController
@RequestMapping("/api/v1/ci/repositories")
public class CiRepositoryController {

    private final RepositoryQueryService queryService;

    private final RepositoryCommandService commandService;

    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造。
     *
     * @param queryService     读服务
     * @param commandService   写服务
     * @param operatorResolver 当前操作人解析器（Core）
     */
    public CiRepositoryController(
            RepositoryQueryService queryService,
            RepositoryCommandService commandService,
            CurrentOperatorResolver operatorResolver) {
        this.queryService = queryService;
        this.commandService = commandService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 仓库列表（端点 1）。
     *
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("ci:pipeline:view")
    @Operation(summary = "仓库列表")
    public Result<PageResult<RepositoryResponse>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        RepositoryQueryService.RepositoryPage slice =
                queryService.list(TenantContext.requireId(), page, pageSize);
        return Result.success(PageResult.of(
                slice.records().stream().map(RepositoryResponse::from).toList(),
                slice.page(), slice.pageSize(), slice.total()));
    }

    /**
     * 新建仓库（端点 2——**响应回显一次 webhookToken**；201 Created）。
     *
     * @param request 请求
     * @return 新建的仓库 + 明文 token（只此一次）
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("ci:repository:manage")
    @Operation(summary = "新建仓库（⚠️ 高危；webhookToken 只回显一次）")
    public Result<RepositoryCreatedResponse> create(@Valid @RequestBody SaveRepositoryRequest request) {
        long tenantId = TenantContext.requireId();
        RepositoryCommandService.Created created = commandService.create(
                tenantId, request.toCommand(), operatorResolver.resolve(), Instant.now());
        return Result.success(RepositoryCreatedResponse.from(created.view(), created.webhookToken()));
    }

    /**
     * 修改仓库（端点 3——改名 / 分支 / 启停）。
     *
     * @param id      标识
     * @param request 请求
     * @return 更新后的仓库
     */
    @PatchMapping("/{id}")
    @RequiresPermission("ci:repository:manage")
    @Operation(summary = "修改仓库（改名 / 分支 / 启停）")
    public Result<RepositoryResponse> update(
            @PathVariable long id, @Valid @RequestBody UpdateRepositoryRequest request) {
        long tenantId = TenantContext.requireId();
        return Result.success(RepositoryResponse.from(commandService.update(
                tenantId, id, request.toCommand(), operatorResolver.resolve(), Instant.now())));
    }

    /**
     * 软删仓库（端点 4——⚠️ {@code version} 与 {@code confirmed} 走 **query**）。
     *
     * @param id        标识
     * @param version   期望版本
     * @param confirmed 二次确认
     * @return 空成功
     */
    @DeleteMapping("/{id}")
    @RequiresPermission("ci:repository:manage")
    @Operation(summary = "删除仓库（软删；运行历史保留）")
    public Result<Void> delete(
            @PathVariable long id,
            @RequestParam Long version,
            @RequestParam(required = false) Boolean confirmed) {
        commandService.softDelete(
                TenantContext.requireId(), id, version, confirmed, operatorResolver.resolve(), Instant.now());
        return Result.success(null);
    }

    /**
     * 轮换 webhook token（端点 5——**旧 token 立即失效**；新明文只回显一次）。
     *
     * @param id        标识
     * @param confirmed 二次确认
     * @return 新明文 token
     */
    @PostMapping("/{id}/rotate-webhook")
    @RequiresPermission("ci:repository:manage")
    @Operation(summary = "轮换 webhook token（旧 token 立即失效）")
    public Result<WebhookTokenResponse> rotateWebhook(
            @PathVariable long id, @RequestParam(required = false) Boolean confirmed) {
        long tenantId = TenantContext.requireId();
        RepositoryCommandService.Rotated rotated = commandService.rotateWebhookToken(
                tenantId, id, confirmed, operatorResolver.resolve(), Instant.now());
        com.nexora.cicd.application.RepositoryView view =
                queryService.viewOf(queryService.requireExisting(tenantId, id));
        return Result.success(new WebhookTokenResponse(
                rotated.webhookToken(),
                RepositoryCreatedResponse.webhookPath(view.providerKind(), rotated.webhookToken())));
    }
}
