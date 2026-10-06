package com.nexora.resource.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.resource.application.DiscoveryService;
import com.nexora.resource.application.ResourceQueryService;
import com.nexora.resource.application.query.ResourceViews.DiscoveryRunView;
import com.nexora.resource.domain.model.DiscoveryRun;
import com.nexora.resource.domain.model.DiscoveryTriggerSource;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 发现端点（{@code 04-api-contract} §2.1 的 3 个）。
 *
 * <h2>⚠️⚠️ 触发发现返回 <u>202</u> 而不是 200</h2>
 * <p>{@code 04-api-contract} §1.3：发现是<strong>异步</strong>的 ——
 * 一次发现最多 120 秒，而<strong>反向代理的默认读超时是 60 秒</strong>。
 * <p>同步返回会在 60 秒被代理切断 → 前端看到 <strong>504</strong>，
 * 而<strong>发现其实还在跑</strong>。
 * <p>⚠️ 那是最坏的一类失败：「请求超时但操作已完成」——
 * 用户重试会撞上 {@code 409}（已有发现在跑），
 * 而<strong>他不知道第一次其实成功了</strong>。
 *
 * <h2>⚠️ 409 的 {@code data} 里带 {@code runId}</h2>
 * <p>前端可以<strong>直接开始轮询那一次</strong>，
 * 而不是弹「请稍后再试」让用户干等。
 */
@Tag(name = "资源发现", description = "触发发现、查看轮次与差异")
@RestController
@RequestMapping("/api/v1")
public class DiscoveryController {

    private final DiscoveryService discoveryService;
    private final ResourceQueryService queryService;

    /**
     * 构造。
     *
     * @param discoveryService 发现编排
     * @param queryService     读服务
     */
    public DiscoveryController(
            DiscoveryService discoveryService, ResourceQueryService queryService) {
        this.discoveryService = discoveryService;
        this.queryService = queryService;
    }

    /**
     * 触发一次发现（**异步**）。
     *
     * @param serverId 服务器标识
     * @return 202 + 轮次
     */
    @PostMapping("/servers/{serverId}/discovery-runs")
    @RequiresPermission("resource:discover")
    @Operation(summary = "触发资源发现（异步，202）")
    public ResponseEntity<Result<TriggerResponse>> trigger(@PathVariable long serverId) {
        DiscoveryRun run = discoveryService.trigger(serverId, DiscoveryTriggerSource.MANUAL);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(Result.success(new TriggerResponse(run.id(), run.status().code(),
                        run.startedAt())));
    }

    /**
     * 列出一台服务器的历史轮次。
     *
     * @param serverId   服务器标识
     * @param pageNumber 页码
     * @param pageSize   每页条数
     * @return 分页结果
     */
    @GetMapping("/servers/{serverId}/discovery-runs")
    @RequiresPermission("resource:view")
    @Operation(summary = "发现轮次历史")
    public Result<PageResult<RunSummaryResponse>> list(
            @PathVariable long serverId,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        return Result.success(PageResult.of(
                queryService.runsOf(serverId, pageNumber, pageSize).stream()
                        .map(run -> new RunSummaryResponse(
                                run.id(), run.status().code(), run.startedAt(), run.finishedAt(),
                                run.triggerSource().code(), run.triggeredBy()))
                        .toList(),
                pageNumber, pageSize, queryService.runCount(serverId)));
    }

    /**
     * 读一轮发现的详情（含逐条命令与差异）。
     *
     * @param runId 轮次标识
     * @return 轮次详情
     */
    @GetMapping("/discovery-runs/{runId}")
    @RequiresPermission("resource:view")
    @Operation(summary = "发现轮次详情（逐条命令 + 差异）")
    public Result<DiscoveryRunView> detail(@PathVariable long runId) {
        return Result.success(queryService.runDetail(runId));
    }

    /**
     * 触发发现后的响应（{@code 04-api-contract} §3.1）。
     *
     * @param runId     轮次标识（**前端据此轮询**）
     * @param status    状态（恒为 {@code RUNNING}）
     * @param startedAt 开始时间
     */
    public record TriggerResponse(Long runId, String status, Instant startedAt) {
    }

    /**
     * 轮次列表项。
     *
     * @param id            标识
     * @param status        状态
     * @param startedAt     开始时间
     * @param finishedAt    结束时间（可为 {@code null}）
     * @param triggerSource 触发来源
     * @param triggeredBy   触发者
     */
    public record RunSummaryResponse(
            Long id, String status, Instant startedAt, Instant finishedAt,
            String triggerSource, String triggeredBy) {
    }
}
