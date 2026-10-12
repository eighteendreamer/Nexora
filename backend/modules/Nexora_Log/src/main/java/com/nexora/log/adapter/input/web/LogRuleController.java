package com.nexora.log.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.log.adapter.input.web.dto.LogRuleResponse;
import com.nexora.log.adapter.input.web.dto.SaveLogRuleRequest;
import com.nexora.log.application.LogRuleCommandService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import org.springframework.http.HttpStatus;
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
 * 日志规则端点（{@code 04} §2.3 的端点 6–8）。
 *
 * <h2>⚠️ 写端点全部是 {@code log:rule:manage} 且<strong>高危</strong></h2>
 * <p>改一条规则会<strong>静默改变告警行为</strong> —— 「以为它在盯着」而实际没有。
 *
 * <h2>⚠️ 没有 {@code DELETE}；没有行级「确认 / 静默」端点</h2>
 * <p>前者同源（只停用）；后者是 v1 的刻意取舍（冷却在规则级 —— {@code 02} §5.3）。
 */
@Tag(name = "日志规则", description = "日志规则的增改查")
@RestController
@RequestMapping("/api/v1/log/rules")
public class LogRuleController {

    private final LogRuleCommandService ruleService;
    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造。
     *
     * @param ruleService      规则服务（读 + 写在同一处）
     * @param operatorResolver 当前操作人解析器
     */
    public LogRuleController(
            LogRuleCommandService ruleService, CurrentOperatorResolver operatorResolver) {
        this.ruleService = ruleService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 规则列表（端点 6 —— 每行联告警状态）。
     *
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("log:view")
    @Operation(summary = "日志规则列表（含告警状态）")
    public Result<PageResult<LogRuleResponse>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        LogRuleCommandService.RulePage slice =
                ruleService.page(TenantContext.requireId(), page, pageSize);
        return Result.success(PageResult.of(
                slice.records().stream().map(LogRuleResponse::from).toList(),
                slice.page(), slice.pageSize(), slice.total()));
    }

    /**
     * 新建规则（端点 7，<strong>高危，需二次确认</strong>；201 Created）。
     *
     * @param request 请求
     * @return 新建的规则
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("log:rule:manage")
    @Operation(summary = "新建日志规则（⚠️ 高危：会静默改变告警行为）")
    public Result<LogRuleResponse> create(@Valid @RequestBody SaveLogRuleRequest request) {
        var saved = ruleService.create(
                TenantContext.requireId(), request.toCommand(), operatorResolver.resolve(),
                Instant.now());
        return Result.success(LogRuleResponse.from(
                new LogRuleCommandService.RuleView(saved, null, null)));
    }

    /**
     * 修改规则（端点 8，<strong>高危，需二次确认</strong>；含 {@code enabled}）。
     *
     * @param id      规则标识
     * @param request 请求
     * @return 更新后的规则
     */
    @PatchMapping("/{id}")
    @RequiresPermission("log:rule:manage")
    @Operation(summary = "修改日志规则（含启用 / 停用；⚠️ 高危，需二次确认）")
    public Result<LogRuleResponse> update(
            @PathVariable long id, @Valid @RequestBody SaveLogRuleRequest request) {
        var saved = ruleService.update(
                TenantContext.requireId(), id, request.toCommand(), operatorResolver.resolve(),
                Instant.now());
        return Result.success(LogRuleResponse.from(
                new LogRuleCommandService.RuleView(saved, null, null)));
    }
}
