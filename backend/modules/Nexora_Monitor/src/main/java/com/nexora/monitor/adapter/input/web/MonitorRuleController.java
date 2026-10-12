package com.nexora.monitor.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.monitor.adapter.input.web.dto.AlertRuleResponse;
import com.nexora.monitor.adapter.input.web.dto.SaveAlertRuleRequest;
import com.nexora.monitor.application.AlertRuleCommandService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
 * 告警规则端点（{@code 04-api-contract} §2.5 的端点 13 / 14 + {@code PATCH}）。
 *
 * <h2>⚠️⚠️ 写端点<u>全部</u>是 {@code monitor:rule:manage} 且<strong>高危</strong></h2>
 * <p>改一条规则会<strong>静默改变告警行为</strong> ——
 * 「以为它在盯着」而实际没有，是<strong>最坏的一类错误</strong>
 * （{@code 05-permission-matrix} §1.3）。
 *
 * <h2>⚠️ 没有 {@code DELETE}</h2>
 * <p>用 {@code enabled = false} 停用 —— 删掉会让历史 {@code alert} 的
 * {@code rule_id} 引用<strong>悬空</strong>，而「当时是哪条规则报的」正是排障要回答的
 * （{@code MEMORY.md} 4.14：有历史引用的实体不删，只停用）。
 */
@Tag(name = "监控告警规则", description = "规则的增改查")
@RestController
@RequestMapping("/api/v1/monitor/rules")
public class MonitorRuleController {

    private final AlertRuleCommandService ruleService;

    /**
     * 构造。
     *
     * @param ruleService 规则服务（读 + 写在同一处，见它的类注释）
     */
    public MonitorRuleController(AlertRuleCommandService ruleService) {
        this.ruleService = ruleService;
    }

    /**
     * 规则列表（端点 13）。
     *
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("monitor:view")
    @Operation(summary = "告警规则列表")
    public Result<PageResult<AlertRuleResponse>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var slice = ruleService.list(page, pageSize);
        return Result.success(PageResult.of(
                slice.items().stream().map(AlertRuleResponse::from).toList(),
                slice.total(),
                slice.pageNumber(),
                slice.pageSize()));
    }

    /**
     * 新建规则（端点 14，<strong>高危，需二次确认</strong>）。
     *
     * <p>⚠️ <strong>201</strong>（不是 200）—— 平台约定：<strong>新建资源</strong>返回
     * {@code 201 Created}（与 M03 / M06 / M07 / M08 一致；2026-10-12 对齐）。
     *
     * @param request 请求
     * @return 新建的规则
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("monitor:rule:manage")
    @Operation(summary = "新建告警规则（⚠️ 高危：会静默改变告警行为）")
    public Result<AlertRuleResponse> create(@Valid @RequestBody SaveAlertRuleRequest request) {
        return Result.success(
                AlertRuleResponse.from(ruleService.create(request.toCommand())));
    }

    /**
     * 修改规则（{@code PATCH}，<strong>高危，需二次确认</strong>）。
     *
     * @param id      规则标识
     * @param request 请求
     * @return 更新后的规则
     */
    @PatchMapping("/{id}")
    @RequiresPermission("monitor:rule:manage")
    @Operation(summary = "修改告警规则（含 enabled 停用；⚠️ 高危，需二次确认）")
    public Result<AlertRuleResponse> update(
            @PathVariable long id, @Valid @RequestBody SaveAlertRuleRequest request) {
        return Result.success(
                AlertRuleResponse.from(ruleService.update(id, request.toCommand())));
    }
}
