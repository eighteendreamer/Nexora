package com.nexora.cicd.adapter.input.web;

import com.nexora.cicd.adapter.input.web.dto.PipelineDetailResponse;
import com.nexora.cicd.adapter.input.web.dto.PipelineResponse;
import com.nexora.cicd.adapter.input.web.dto.SavePipelineRequest;
import com.nexora.cicd.adapter.input.web.dto.TriggerRunRequest;
import com.nexora.cicd.adapter.input.web.dto.TriggerRunResponse;
import com.nexora.cicd.adapter.input.web.dto.UpdatePipelineRequest;
import com.nexora.cicd.application.PipelineCommandService;
import com.nexora.cicd.application.PipelineQueryService;
import com.nexora.cicd.application.TriggerService;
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
 * 流水线端点（{@code 04} §2.2 的端点 6–11：列表 / 新建 / 详情 / 修改 / 软删 / 手动触发）。
 *
 * <h2>⚠️ 三个写端点与触发全是高危</h2>
 * <p>写 YAML = 定义在目标机执行什么（{@code ci:pipeline:manage}）；触发 =
 * 对共享环境放行（{@code ci:run:trigger}）——{@code confirmed} 的判定在服务层（缺 → 428）。
 *
 * <h2>⚠️ 触发是 **202 即返**（D101——执行在专用线程，不占 HTTP 线程）</h2>
 */
@Tag(name = "CI/CD 流水线", description = "流水线定义（YAML）与手动触发")
@RestController
@RequestMapping("/api/v1/ci/pipelines")
public class CiPipelineController {

    private final PipelineQueryService queryService;

    private final PipelineCommandService commandService;

    private final TriggerService triggerService;

    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造。
     *
     * @param queryService     读服务
     * @param commandService   写服务
     * @param triggerService   触发服务（Manual）
     * @param operatorResolver 当前操作人解析器（Core）
     */
    public CiPipelineController(
            PipelineQueryService queryService,
            PipelineCommandService commandService,
            TriggerService triggerService,
            CurrentOperatorResolver operatorResolver) {
        this.queryService = queryService;
        this.commandService = commandService;
        this.triggerService = triggerService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 流水线列表（端点 6——含 lastRun；M10 不可用时降级）。
     *
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("ci:pipeline:view")
    @Operation(summary = "流水线列表（含最近运行摘要）")
    public Result<PageResult<PipelineResponse>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        PipelineQueryService.PipelinePage slice =
                queryService.list(TenantContext.requireId(), page, pageSize);
        PageResult<PipelineResponse> pageResult = PageResult.of(
                slice.records().stream().map(PipelineResponse::from).toList(),
                slice.page(), slice.pageSize(), slice.total());
        if (slice.degraded()) {
            // M10 不可用 → 200 + degradations（runnerServerName 为空——读可降级）
            return Result.success(pageResult, java.util.List.of(
                    com.nexora.core.common.response.Degradation.of(
                            "server", "CI_RUNNER_NAME_UNAVAILABLE",
                            "服务器模块当前不可用——执行器名称未取得（不影响其它信息）")));
        }
        return Result.success(pageResult);
    }

    /**
     * 新建流水线（端点 7；201 Created——YAML 校验在服务层）。
     *
     * @param request 请求
     * @return 详情
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("ci:pipeline:manage")
    @Operation(summary = "新建流水线（⚠️ 高危：写 YAML = 定义在目标机执行什么）")
    public Result<PipelineDetailResponse> create(@Valid @RequestBody SavePipelineRequest request) {
        PipelineDetailResponse response = PipelineDetailResponse.from(commandService.create(
                TenantContext.requireId(), request.toCommand(), operatorResolver.resolve(), Instant.now()));
        return Result.success(response);
    }

    /**
     * 流水线详情（端点 8——yamlText 完整返回）。
     *
     * @param id 标识
     * @return 详情
     */
    @GetMapping("/{id}")
    @RequiresPermission("ci:pipeline:view")
    @Operation(summary = "流水线详情（含 YAML 原文）")
    public Result<PipelineDetailResponse> detail(@PathVariable long id) {
        return Result.success(PipelineDetailResponse.from(
                queryService.detail(TenantContext.requireId(), id)));
    }

    /**
     * 修改流水线（端点 9——定义保存 / 启停两条路径）。
     *
     * @param id      标识
     * @param request 请求
     * @return 详情
     */
    @PatchMapping("/{id}")
    @RequiresPermission("ci:pipeline:manage")
    @Operation(summary = "修改流水线（保存定义涨修订；启停不涨）")
    public Result<PipelineDetailResponse> update(
            @PathVariable long id, @Valid @RequestBody UpdatePipelineRequest request) {
        PipelineDetailResponse response = PipelineDetailResponse.from(commandService.update(
                TenantContext.requireId(), id, request.toCommand(), operatorResolver.resolve(), Instant.now()));
        return Result.success(response);
    }

    /**
     * 软删流水线（端点 10——⚠️ {@code version} 与 {@code confirmed} 走 **query**）。
     *
     * @param id        标识
     * @param version   期望版本
     * @param confirmed 二次确认
     * @return 空成功
     */
    @DeleteMapping("/{id}")
    @RequiresPermission("ci:pipeline:manage")
    @Operation(summary = "删除流水线（软删；运行历史与修订保留）")
    public Result<Void> delete(
            @PathVariable long id,
            @RequestParam Long version,
            @RequestParam(required = false) Boolean confirmed) {
        commandService.softDelete(
                TenantContext.requireId(), id, version, confirmed, operatorResolver.resolve(), Instant.now());
        return Result.success(null);
    }

    /**
     * 手动触发（端点 11——**202 即返**，返回 runId）。
     *
     * @param id      流水线标识
     * @param request 请求（变量覆盖 + 确认）
     * @return {@code {runId, status}}
     */
    @PostMapping("/{id}/runs")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @RequiresPermission("ci:run:trigger")
    @Operation(summary = "手动触发运行（⚠️ 高危；202 即返——执行在专用线程）")
    public Result<TriggerRunResponse> trigger(
            @PathVariable long id, @Valid @RequestBody TriggerRunRequest request) {
        long runId = triggerService.triggerManual(
                TenantContext.requireId(),
                request.toCommand(id),
                operatorResolver.resolve(),
                Instant.now());
        return Result.success(new TriggerRunResponse(runId, "PENDING"));
    }
}
