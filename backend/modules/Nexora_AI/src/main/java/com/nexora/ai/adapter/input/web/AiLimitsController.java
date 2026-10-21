package com.nexora.ai.adapter.input.web;

import com.nexora.ai.application.AiQueryService;
import com.nexora.ai.application.AiViews;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 限额与用量端点（{@code 04} §2.1 的端点 4 + 概览页需要的用量）。
 *
 * <h2>⚠️ 为什么有 {@code /usage}</h2>
 * <p>`07` §二 的概览页头部要显示「今日调用 M 次（上限 L）· 失败 K 次」——
 * 而调用记录端点（{@code /ai/invocations}）是**分页**的，前端拿它数总数只能靠翻页。
 * → 这个端点是**页面要、契约漏写**的那一类（与 M21 补 4 条端点同型）。
 */
@Tag(name = "AI 限额与用量", description = "上下文/输出/日调用上限 + 今日用量")
@RestController
@RequestMapping("/api/v1/ai")
public class AiLimitsController {

    private final AiQueryService queryService;

    /**
     * 构造。
     *
     * @param queryService 读服务
     */
    public AiLimitsController(AiQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 限额（端点 4）。
     *
     * @return 限额
     */
    @GetMapping("/limits")
    @RequiresPermission("ai:view")
    @Operation(summary = "AI 限额（前端表单不要硬编码上限）")
    public Result<AiViews.LimitsView> limits() {
        return Result.success(queryService.limits(TenantContext.requireId()));
    }

    /**
     * 今日用量（端点 15）。
     *
     * @return 用量
     */
    @GetMapping("/usage")
    @RequiresPermission("ai:view")
    @Operation(summary = "今日用量（含失败 —— 失败也花钱）")
    public Result<AiViews.UsageView> usage() {
        return Result.success(queryService.usage(TenantContext.requireId(), Instant.now()));
    }
}
