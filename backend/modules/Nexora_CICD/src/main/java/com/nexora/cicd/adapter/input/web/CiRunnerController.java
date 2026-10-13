package com.nexora.cicd.adapter.input.web;

import com.nexora.cicd.adapter.input.web.dto.LimitsResponse;
import com.nexora.cicd.adapter.input.web.dto.RunnerResponse;
import com.nexora.cicd.application.LimitsQueryService;
import com.nexora.cicd.application.RunnerQueryService;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 执行器与上限端点（{@code 04} §2.6 的端点 24–25）。
 *
 * <h2>⚠️ M10 不可用 → 200 + {@code degradations}（不是 5xx）</h2>
 * <p>执行器页是**只读投影**——展示不出服务器不改变世界（照 M13/M17 的读可降级口径）；
 * 前端据 {@code degradations} 区分「M10 里没有服务器」与「未取得（见说明）」。
 */
@Tag(name = "CI/CD 执行器", description = "执行器（M10 服务器投影）与上限元数据")
@RestController
@RequestMapping("/api/v1/ci")
public class CiRunnerController {

    private final RunnerQueryService runnerQueryService;

    private final LimitsQueryService limitsQueryService;

    /**
     * 构造。
     *
     * @param runnerQueryService 执行器投影
     * @param limitsQueryService 上限元数据
     */
    public CiRunnerController(
            RunnerQueryService runnerQueryService, LimitsQueryService limitsQueryService) {
        this.runnerQueryService = runnerQueryService;
        this.limitsQueryService = limitsQueryService;
    }

    /**
     * 执行器列表（端点 24——M10 服务器投影 + 使用情况）。
     *
     * @return 投影列表（M10 不可用时 200 + degradations）
     */
    @GetMapping("/runners")
    @RequiresPermission("ci:pipeline:view")
    @Operation(summary = "执行器列表（M10 服务器投影；不可用时 200 + degradations）")
    public Result<List<RunnerResponse>> runners() {
        RunnerQueryService.RunnerPage page = runnerQueryService.list(TenantContext.requireId());
        List<RunnerResponse> records = page.records().stream().map(RunnerResponse::from).toList();
        if (page.degraded()) {
            return Result.success(records, List.of(Degradation.of(
                    "server", "CI_RUNNERS_UNAVAILABLE",
                    "服务器模块当前不可用——未取得执行器列表（不代表 M10 里没有服务器）")));
        }
        return Result.success(records);
    }

    /**
     * 上限元数据（端点 25——前端不硬编码）。
     *
     * @return 上限
     */
    @GetMapping("/limits")
    @RequiresPermission("ci:pipeline:view")
    @Operation(summary = "上限元数据（单步超时 / 保留期 / 段上限）")
    public Result<LimitsResponse> limits() {
        return Result.success(LimitsResponse.from(
                limitsQueryService.limits(TenantContext.requireId())));
    }
}
