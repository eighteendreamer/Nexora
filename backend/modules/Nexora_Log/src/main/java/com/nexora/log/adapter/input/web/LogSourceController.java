package com.nexora.log.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.log.adapter.input.web.dto.CollectResponse;
import com.nexora.log.adapter.input.web.dto.LogSourceResponse;
import com.nexora.log.adapter.input.web.dto.SaveLogSourceRequest;
import com.nexora.log.application.LogSourceCommandService;
import com.nexora.log.application.LogSourceQueryService;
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
 * 日志源端点（{@code 04} §2.2 的端点 2–5）。
 *
 * <h2>⚠️ 写端点全部是 {@code log:source:manage} 且<strong>高危</strong></h2>
 * <p>它决定<strong>平台去目标机读什么</strong> —— 新的读取面
 * （路径白名单管形状，不管「这个文件该不该被读」）。
 *
 * <h2>⚠️ 没有 {@code DELETE}（只停用）</h2>
 * <p>历史日志按 {@code source_id} 打标签留在 Loki —— 删了配置，
 * 过去的日志就<strong>永远失去「它是什么」</strong>（{@code MEMORY.md} 4.14）。
 */
@Tag(name = "日志源", description = "日志源的增改查 + 立即采集")
@RestController
@RequestMapping("/api/v1/log/sources")
public class LogSourceController {

    private final LogSourceQueryService queryService;
    private final LogSourceCommandService commandService;
    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造。
     *
     * @param queryService     读服务
     * @param commandService   写服务
     * @param operatorResolver 当前操作人解析器（Core）
     */
    public LogSourceController(
            LogSourceQueryService queryService,
            LogSourceCommandService commandService,
            CurrentOperatorResolver operatorResolver) {
        this.queryService = queryService;
        this.commandService = commandService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 源列表（端点 2 —— 每行带游标摘要与服务器名）。
     *
     * @param serverId 服务器过滤（可空）
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("log:view")
    @Operation(summary = "日志源列表（含游标摘要）")
    public Result<PageResult<LogSourceResponse>> list(
            @RequestParam(required = false) Long serverId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        LogSourceQueryService.SourcePage slice =
                queryService.page(TenantContext.requireId(), serverId, page, pageSize);
        return Result.success(PageResult.of(
                slice.records().stream().map(LogSourceResponse::from).toList(),
                slice.page(), slice.pageSize(), slice.total()));
    }

    /**
     * 新建源（端点 3，<strong>高危，需二次确认</strong>；201 Created）。
     *
     * @param request 请求
     * @return 新建的源
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("log:source:manage")
    @Operation(summary = "新建日志源（⚠️ 高危：决定平台去目标机读什么）")
    public Result<LogSourceResponse> create(@Valid @RequestBody SaveLogSourceRequest request) {
        var saved = commandService.create(
                TenantContext.requireId(), request.toCommand(), operatorResolver.resolve(),
                Instant.now());
        return Result.success(LogSourceResponse.from(
                new LogSourceQueryService.SourceView(saved, null, null)));
    }

    /**
     * 修改源（端点 4，<strong>高危，需二次确认</strong>；含 {@code enabled} 停用）。
     *
     * @param id      源标识
     * @param request 请求
     * @return 更新后的源
     */
    @PatchMapping("/{id}")
    @RequiresPermission("log:source:manage")
    @Operation(summary = "修改日志源（含停用；⚠️ 高危，需二次确认；类型不可改）")
    public Result<LogSourceResponse> update(
            @PathVariable long id, @Valid @RequestBody SaveLogSourceRequest request) {
        var saved = commandService.update(
                TenantContext.requireId(), id, request.toCommand(), operatorResolver.resolve(),
                Instant.now());
        return Result.success(LogSourceResponse.from(
                new LogSourceQueryService.SourceView(saved, null, null)));
    }

    /**
     * 立即采集一次（端点 5 —— ⚠️ **结果不是错误**，恒 200）。
     *
     * <p>⚠️ <strong>不要 {@code confirmed}</strong>：对已确认过的源配置做一次读取 ——
     * 创建该源时已经确认过（与 M12 的「立即探测」刻意不同，{@code 04} §2.4）。
     *
     * @param id 源标识
     * @return 采集结果（{@code success:false} + {@code failureKind} 也是 200）
     */
    @PostMapping("/{id}/collect")
    @RequiresPermission("log:source:manage")
    @Operation(summary = "立即采集一次（失败也是 200：success=false + failureKind）")
    public Result<CollectResponse> collect(@PathVariable long id) {
        return Result.success(CollectResponse.from(commandService.collect(
                TenantContext.requireId(), id, operatorResolver.resolve(), Instant.now())));
    }
}
