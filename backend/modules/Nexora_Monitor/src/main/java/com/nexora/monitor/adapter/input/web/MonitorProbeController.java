package com.nexora.monitor.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.monitor.adapter.input.web.dto.ProbeResponse;
import com.nexora.monitor.adapter.input.web.dto.ProbeRunResponse;
import com.nexora.monitor.adapter.input.web.dto.SaveProbeRequest;
import com.nexora.monitor.application.ProbeCommandService;
import com.nexora.monitor.application.ProbeQueryService;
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
 * 探测项端点（{@code 04-api-contract} §2.2 / §2.3 的端点 5–9）。
 *
 * <h2>⚠️⚠️ 写端点（6 / 7 / 8）<u>全部</u>是 {@code monitor:probe:manage} 且<strong>高危</strong></h2>
 * <p>两个理由，缺一不可（{@code 04} §2.2）：
 * <ol>
 *   <li>它让平台<strong>出站请求用户给的地址</strong> —— 这是 SSRF 面
 *       （{@code OutboundAddressPolicy} 拦的是<strong>地址</strong>，
 *       而「谁能发起出站请求」本身也要收紧）；</li>
 *   <li>探测本身是<strong>对目标的一次访问</strong>（可能被目标方视为扫描）。</li>
 * </ol>
 * ⚠️ 因此端点 8（立即探测）<strong>归 {@code probe:manage} 而不是 {@code view}</strong> ——
 * 否则只读用户就变成了一个<strong>扫描器</strong>。
 *
 * <h2>⚠️ 没有 {@code DELETE}</h2>
 * <p>用 {@code enabled = false} 停用（{@code 02} §3.1）——
 * 删掉会让历史 {@code probe_result} 的引用<strong>悬空</strong>，
 * 而「当时的探测记录是谁产生的」正是排障要回答的。
 */
@Tag(name = "监控探测项", description = "探测项的增改查、立即探测、探测记录")
@RestController
@RequestMapping("/api/v1/monitor/probes")
public class MonitorProbeController {

    private final ProbeQueryService probeQueryService;
    private final ProbeCommandService probeCommandService;

    /**
     * 构造。
     *
     * @param probeQueryService   查询服务
     * @param probeCommandService 命令服务
     */
    public MonitorProbeController(
            ProbeQueryService probeQueryService, ProbeCommandService probeCommandService) {
        this.probeQueryService = probeQueryService;
        this.probeCommandService = probeCommandService;
    }

    /**
     * 探测项列表（端点 5）。
     *
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("monitor:view")
    @Operation(summary = "探测项列表")
    public Result<PageResult<ProbeResponse>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var slice = probeQueryService.list(page, pageSize);
        return Result.success(PageResult.of(
                slice.items().stream().map(ProbeResponse::from).toList(),
                slice.total(),
                slice.pageNumber(),
                slice.pageSize()));
    }

    /**
     * 新建探测项（端点 6，<strong>高危，需二次确认</strong>）。
     *
     * <p>⚠️ <strong>201</strong>（不是 200）—— 平台约定：<strong>新建资源</strong>返回
     * {@code 201 Created}（M03 / M06 / M07 / M08 的契约逐字如此；
     * 2026-10-12 由新增的「改类型被拒」用例实测暴露本端点此前返回 200，已对齐）。
     *
     * @param request 请求
     * @return 新建的探测项
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("monitor:probe:manage")
    @Operation(summary = "新建探测项（⚠️ 高危：会让平台出站请求该地址）")
    public Result<ProbeResponse> create(@Valid @RequestBody SaveProbeRequest request) {
        return Result.success(
                ProbeResponse.from(probeCommandService.create(request.toCommand())));
    }

    /**
     * 修改探测项（端点 7，<strong>高危，需二次确认</strong>）。
     *
     * @param id      探测项标识
     * @param request 请求
     * @return 更新后的探测项
     */
    @PatchMapping("/{id}")
    @RequiresPermission("monitor:probe:manage")
    @Operation(summary = "修改探测项（含 enabled 停用；⚠️ 高危，需二次确认）")
    public Result<ProbeResponse> update(
            @PathVariable long id, @Valid @RequestBody SaveProbeRequest request) {
        return Result.success(
                ProbeResponse.from(probeCommandService.update(id, request.toCommand())));
    }

    /**
     * 立即探测一次（端点 8，<strong>高危，需二次确认</strong>）。
     *
     * <p>⚠️⚠️ <strong>探测失败仍然返回 200</strong> —— 「连不上」正是它要测的东西。
     *
     * @param id      探测项标识
     * @param request 只用到 {@code confirmed}
     * @return 探测结果
     */
    @PostMapping("/{id}/run")
    @RequiresPermission("monitor:probe:manage")
    @Operation(summary = "立即探测一次（⚠️ 高危；失败也返回 200）")
    public Result<ProbeRunResponse> run(
            @PathVariable long id, @RequestBody(required = false) SaveProbeRequest request) {
        Boolean confirmed = request == null ? null : request.confirmed();
        return Result.success(ProbeRunResponse.from(probeCommandService.runNow(id, confirmed)));
    }

    /**
     * 探测记录（端点 9，<strong>倒序</strong>）。
     *
     * @param id       探测项标识
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @GetMapping("/{id}/results")
    @RequiresPermission("monitor:view")
    @Operation(summary = "探测记录（分页，倒序）")
    public Result<PageResult<ProbeResponse.Result>> results(
            @PathVariable long id,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var slice = probeQueryService.results(id, page, pageSize);
        return Result.success(PageResult.of(
                slice.items().stream().map(ProbeResponse.Result::from).toList(),
                slice.total(),
                slice.pageNumber(),
                slice.pageSize()));
    }
}
