package com.nexora.cicd.adapter.input.web;

import com.nexora.cicd.adapter.input.web.dto.LogsResponse;
import com.nexora.cicd.adapter.input.web.dto.RunDetailResponse;
import com.nexora.cicd.adapter.input.web.dto.RunResponse;
import com.nexora.cicd.adapter.input.web.dto.TriggerRunResponse;
import com.nexora.cicd.application.RunOrchestrationService;
import com.nexora.cicd.application.RunQueryService;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 运行端点（{@code 04} §2.3 的端点 12–16：列表 / 详情 / 分段日志 / 取消 / 重试）。
 *
 * <h2>⚠️ 读挂 {@code ci:pipeline:view}、写动作挂 {@code ci:run:trigger}</h2>
 * <p>取消/重试是**执行动作**（重试 = 重放一次执行）——与「看」分开（{@code 05} §1.3）。
 * 取消**不要** confirmed（{@code 04} §一 的 11 处不含它）；重试**要**（428）。
 */
@Tag(name = "CI/CD 运行", description = "运行记录、分段日志与取消/重试")
@RestController
@RequestMapping("/api/v1/ci/runs")
public class CiRunController {

    private final RunQueryService queryService;

    private final RunOrchestrationService orchestrationService;

    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造。
     *
     * @param queryService         读服务
     * @param orchestrationService 编排服务（取消 / 重试）
     * @param operatorResolver     当前操作人解析器（Core）
     */
    public CiRunController(
            RunQueryService queryService,
            RunOrchestrationService orchestrationService,
            CurrentOperatorResolver operatorResolver) {
        this.queryService = queryService;
        this.orchestrationService = orchestrationService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 运行列表（端点 12——三个筛选均可空）。
     *
     * @param pipelineId  筛选（可空）
     * @param status      筛选（可空）
     * @param triggerKind 筛选（可空）
     * @param page        页码（从 1 开始）
     * @param pageSize    每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("ci:pipeline:view")
    @Operation(summary = "运行列表（可按流水线 / 状态 / 触发筛选）")
    public Result<PageResult<RunResponse>> list(
            @RequestParam(required = false) Long pipelineId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String triggerKind,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        RunQueryService.RunPage slice = queryService.list(
                TenantContext.requireId(), pipelineId, status, triggerKind, page, pageSize);
        return Result.success(PageResult.of(
                slice.records().stream().map(RunResponse::from).toList(),
                slice.page(), slice.pageSize(), slice.total()));
    }

    /**
     * 运行详情（端点 13）。
     *
     * @param id 标识
     * @return 详情
     */
    @GetMapping("/{id}")
    @RequiresPermission("ci:pipeline:view")
    @Operation(summary = "运行详情（快照字段 + 状态 + 取消位）")
    public Result<RunDetailResponse> detail(@PathVariable long id) {
        return Result.success(RunDetailResponse.from(
                queryService.detail(TenantContext.requireId(), id)));
    }

    /**
     * 分段日志增量拉取（端点 14——前端轮询）。
     *
     * @param id       运行标识
     * @param afterSeq 已读到的序号（可空 = 从 0 起）
     * @return 段 + 状态 + 下一序号
     */
    @GetMapping("/{id}/logs")
    @RequiresPermission("ci:pipeline:view")
    @Operation(summary = "分段日志增量拉取（轮询：只取新段）")
    public Result<LogsResponse> logs(
            @PathVariable long id, @RequestParam(required = false) Integer afterSeq) {
        return Result.success(LogsResponse.from(
                queryService.logs(TenantContext.requireId(), id, afterSeq)));
    }

    /**
     * 请求取消（端点 15——**尽力而为**；不要 confirmed）。
     *
     * @param id 标识
     * @return 空成功
     */
    @PostMapping("/{id}/cancel")
    @RequiresPermission("ci:run:trigger")
    @Operation(summary = "请求取消（尽力而为——正在执行的步骤会跑完才停）")
    public Result<Void> cancel(@PathVariable long id) {
        orchestrationService.cancel(TenantContext.requireId(), id, operatorResolver.resolve());
        return Result.success(null);
    }

    /**
     * 重试（端点 16——**从头跑**；202 即返新 runId）。
     *
     * @param id        标识
     * @param confirmed 二次确认
     * @return {@code {runId, status}}
     */
    @PostMapping("/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @RequiresPermission("ci:run:trigger")
    @Operation(summary = "重试（从头跑——新 run 引用原 run）")
    public Result<TriggerRunResponse> retry(
            @PathVariable long id, @RequestParam(required = false) Boolean confirmed) {
        long newRunId = orchestrationService.retry(
                TenantContext.requireId(), id, confirmed, operatorResolver.resolve(), Instant.now());
        return Result.success(new TriggerRunResponse(newRunId, "PENDING"));
    }
}
