package com.nexora.ai.adapter.input.web;

import com.nexora.ai.application.AiQueryService;
import com.nexora.ai.application.AiRequests;
import com.nexora.ai.application.AiViews;
import com.nexora.ai.application.SqlProposalCommandService;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.database.api.QueryResultSnapshot;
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
 * AI SQL 端点（{@code 04} §2.3 的 5 条）。
 *
 * <h2>⚠️⚠️ 生成用 {@code ai:invoke}，执行用 {@code ai:sql:execute}</h2>
 * <p>两个点分开是**岗位分离**（`05` §1.1）：
 * 合并 = 「让 AI 生成一条 {@code select * from 员工} 然后自己点执行」——
 * 只读白名单挡得住写操作，挡不住 PII 被读出来。
 */
@Tag(name = "AI SQL", description = "自然语言 → 只读 SQL 提案 → 人工确认后执行")
@RestController
@RequestMapping("/api/v1/ai/sql/proposals")
public class AiSqlController {

    private final AiQueryService queryService;

    private final SqlProposalCommandService commandService;

    /**
     * 构造。
     *
     * @param queryService   读服务
     * @param commandService 写服务
     */
    public AiSqlController(
            AiQueryService queryService, SqlProposalCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 生成提案（端点 8 —— 201）。
     *
     * @param request 请求
     * @return 视图
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("ai:invoke")
    @Operation(summary = "生成 SQL 提案（⚠️ 只生成不执行；校验不通过也返回 201，人能看见模型写了什么）")
    public Result<AiViews.SqlProposalView> propose(
            @RequestBody AiRequests.ProposeSql request) {
        return Result.success(commandService.propose(
                TenantContext.requireId(), request, Instant.now()));
    }

    /**
     * 列表（端点 9）。
     *
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页
     */
    @GetMapping
    @RequiresPermission("ai:view")
    @Operation(summary = "提案列表")
    public Result<PageResult<AiViews.SqlProposalView>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return Result.success(queryService.proposals(TenantContext.requireId(), page, pageSize));
    }

    /**
     * 详情（端点 10）。
     *
     * @param id 标识
     * @return 视图
     */
    @GetMapping("/{id}")
    @RequiresPermission("ai:view")
    @Operation(summary = "提案详情（含校验结果）")
    public Result<AiViews.SqlProposalView> detail(@PathVariable long id) {
        return Result.success(queryService.proposal(TenantContext.requireId(), id));
    }

    /**
     * 执行（端点 11 —— ⚠️ 真的读库）。
     *
     * @param id      提案标识
     * @param request 请求（version / confirmed）
     * @return 提案 + 结果集
     */
    @PostMapping("/{id}/execute")
    @RequiresPermission("ai:sql:execute")
    @Operation(summary = "执行提案（⚠️ 需 ai:sql:execute；走 M17 的只读通道）")
    public Result<ExecuteResponse> execute(
            @PathVariable long id, @RequestBody AiRequests.UpdateProposal request) {
        var outcome = commandService.execute(
                TenantContext.requireId(), id, request, Instant.now());
        return Result.success(new ExecuteResponse(outcome.proposal(), outcome.result()));
    }

    /**
     * 拒绝（端点 12）。
     *
     * @param id      提案标识
     * @param request 请求（version / confirmed）
     * @return 视图
     */
    @PostMapping("/{id}/reject")
    @RequiresPermission("ai:sql:execute")
    @Operation(summary = "拒绝提案（终态 —— 要重跑请重新生成）")
    public Result<AiViews.SqlProposalView> reject(
            @PathVariable long id, @RequestBody AiRequests.UpdateProposal request) {
        return Result.success(commandService.reject(
                TenantContext.requireId(), id, request, Instant.now()));
    }

    /**
     * 执行响应（提案状态 + M17 的结果集）。
     *
     * @param proposal 提案
     * @param result   M17 的查询快照（⚠️ 直接复用它的形状，不另造一个）
     */
    public record ExecuteResponse(AiViews.SqlProposalView proposal, QueryResultSnapshot result) {
    }
}
