package com.nexora.ai.adapter.input.web;

import com.nexora.ai.application.AiQueryService;
import com.nexora.ai.application.AiRequests;
import com.nexora.ai.application.AiViews;
import com.nexora.ai.application.AnalysisCommandService;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI Ops 端点（{@code 04} §2.2 的 3 条）。
 *
 * <h2>⚠️ 分析需要 {@code ai:invoke}（高危）</h2>
 * <p>它是**唯一**把租户数据（上下文）发到第三方的动作，且按次花钱。
 */
@Tag(name = "AI 运维分析", description = "送上下文 → 结构化结论（异常/根因/建议/风险/建议动作）")
@RestController
@RequestMapping("/api/v1/ai/ops/analyses")
public class AiOpsController {

    private final AiQueryService queryService;

    private final AnalysisCommandService commandService;

    /**
     * 构造。
     *
     * @param queryService   读服务
     * @param commandService 写服务
     */
    public AiOpsController(
            AiQueryService queryService, AnalysisCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 分析（端点 5 —— 201）。
     *
     * @param request 请求
     * @return 视图
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("ai:invoke")
    @Operation(summary = "开始分析（⚠️ 数据外发 + 按次花钱；上下文超限 → 400 而不是截断）")
    public Result<AiViews.AnalysisView> analyze(@RequestBody AiRequests.AnalyzeOps request) {
        return Result.success(commandService.analyze(
                TenantContext.requireId(), request, Instant.now()));
    }

    /**
     * 历史（端点 6）。
     *
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页
     */
    @GetMapping
    @RequiresPermission("ai:view")
    @Operation(summary = "分析历史（⚠️ 每一行都是成功的结论 —— 失败的调用不产生分析）")
    public Result<PageResult<AiViews.AnalysisView>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return Result.success(queryService.analyses(TenantContext.requireId(), page, pageSize));
    }

    /**
     * 详情（端点 7）。
     *
     * @param id 标识
     * @return 视图
     */
    @GetMapping("/{id}")
    @RequiresPermission("ai:view")
    @Operation(summary = "分析详情")
    public Result<AiViews.AnalysisView> detail(@PathVariable long id) {
        return Result.success(queryService.analysis(TenantContext.requireId(), id));
    }
}
