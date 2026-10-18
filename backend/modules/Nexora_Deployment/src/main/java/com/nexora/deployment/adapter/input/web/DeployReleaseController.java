package com.nexora.deployment.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.deployment.adapter.input.web.dto.CreateReleaseRequest;
import com.nexora.deployment.adapter.input.web.dto.RejectReleaseRequest;
import com.nexora.deployment.adapter.input.web.dto.ReleaseResponse;
import com.nexora.deployment.adapter.input.web.dto.StepsResponse;
import com.nexora.deployment.application.DeployOrchestrationService;
import com.nexora.deployment.application.DeployReleaseCommandService;
import com.nexora.deployment.application.DeployReleaseQueryService;
import com.nexora.deployment.application.ReleaseView;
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
 * 发布端点（{@code 04} §2.3 的端点 9–17）。
 *
 * <h2>⚠️⚠️ 状态迁移是<strong>动作端点</strong>，不是 `PATCH status`</h2>
 * <p>{@code PATCH /releases/{id}} <strong>不存在</strong> ——
 * 「把状态改成 SUCCEEDED」这种请求在契约上就不该有入口（{@code MEMORY.md} 4.8）。
 * 理由三条（{@code 04} §五）：① 状态是<strong>结果</strong>不是输入；
 * ② 每个迁移都带额外必需信息（审批人 / 拒绝理由 / 回滚目标）；
 * ③ 动作端点让<strong>权限可以分开</strong>（{@code approve} vs {@code operate}）。
 *
 * <h2>⚠️ `start` 是 <strong>202 即返</strong></h2>
 * <p>不等待五段跑完（一次健康检查重试就可能 105 秒）。执行在专用线程池，
 * 状态转 `RUNNING` 由服务端在<strong>同步段</strong>完成。
 */
@Tag(name = "部署发布", description = "发布单：发起 / 审批 / 执行 / 回滚 / 部署历史")
@RestController
@RequestMapping("/api/v1/deployment/releases")
public class DeployReleaseController {

    private final DeployReleaseQueryService queryService;

    private final DeployReleaseCommandService commandService;

    private final DeployOrchestrationService orchestrationService;

    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造。
     *
     * @param queryService         读服务
     * @param commandService       审批类写服务
     * @param orchestrationService 编排（发起 / 开始 / 回滚）
     * @param operatorResolver     当前操作人解析器（Core）
     */
    public DeployReleaseController(
            DeployReleaseQueryService queryService,
            DeployReleaseCommandService commandService,
            DeployOrchestrationService orchestrationService,
            CurrentOperatorResolver operatorResolver) {
        this.queryService = queryService;
        this.commandService = commandService;
        this.orchestrationService = orchestrationService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 发布列表（端点 9 —— 租户 + `created_at DESC`）。
     *
     * @param targetId      目标（可空）
     * @param environmentId 环境（可空）
     * @param status        状态过滤（可空 —— 非法值 400）
     * @param page          页码（从 1 开始）
     * @param pageSize      每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("deployment:view")
    @Operation(summary = "发布列表（可按目标 / 环境 / 状态过滤）")
    public Result<PageResult<ReleaseResponse>> list(
            @RequestParam(required = false) Long targetId,
            @RequestParam(required = false) Long environmentId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageResult<ReleaseView> slice = queryService.page(
                TenantContext.requireId(), targetId, environmentId, status, page, pageSize);
        return Result.success(PageResult.of(
                slice.records().stream().map(ReleaseResponse::from).toList(),
                slice.page(),
                slice.pageSize(),
                slice.total()));
    }

    /**
     * 发起发布（端点 10 —— 201）。
     *
     * @param request 请求
     * @return 发布（状态可能是 `PENDING_APPROVAL` 或 `APPROVED`）
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("deployment:release:create")
    @Operation(summary = "发起发布（⚠️ 高危；受保护环境落待审批）")
    public Result<ReleaseResponse> create(@RequestBody CreateReleaseRequest request) {
        return Result.success(ReleaseResponse.from(orchestrationService.request(
                TenantContext.requireId(),
                request.toCommand(),
                operatorResolver.resolve(),
                Instant.now())));
    }

    /**
     * 发布详情（端点 11）。
     *
     * @param id 标识
     * @return 发布
     */
    @GetMapping("/{id}")
    @RequiresPermission("deployment:view")
    @Operation(summary = "发布详情（快照 + 审批字段 + 状态）")
    public Result<ReleaseResponse> detail(@PathVariable long id) {
        return Result.success(ReleaseResponse.from(
                queryService.detail(TenantContext.requireId(), id)));
    }

    /**
     * 部署历史（端点 12 —— 按 `id` 升序）。
     *
     * @param id 发布标识
     * @return 时间线
     */
    @GetMapping("/{id}/steps")
    @RequiresPermission("deployment:view")
    @Operation(summary = "部署历史（每阶段一条；健康检查重试有多条）")
    public Result<StepsResponse> steps(@PathVariable long id) {
        return Result.success(StepsResponse.from(
                queryService.steps(TenantContext.requireId(), id)));
    }

    /**
     * 审批通过（端点 13 —— ⚠️ 自批 409）。
     *
     * @param id        发布标识
     * @param confirmed 二次确认（缺 → 428）
     * @return 发布
     */
    @PostMapping("/{id}/approve")
    @RequiresPermission("deployment:release:approve")
    @Operation(summary = "审批通过（⚠️ 高危；不能审批自己发起的发布）")
    public Result<ReleaseResponse> approve(
            @PathVariable long id, @RequestParam(required = false) Boolean confirmed) {
        return Result.success(ReleaseResponse.from(commandService.approve(
                TenantContext.requireId(), id, confirmed, operatorResolver.resolve(), Instant.now())));
    }

    /**
     * 拒绝（端点 14 —— ⚠️ 不要 428：「不做」是安全方向）。
     *
     * @param id      发布标识
     * @param request 请求（理由必填）
     * @return 发布
     */
    @PostMapping("/{id}/reject")
    @RequiresPermission("deployment:release:approve")
    @Operation(summary = "拒绝发布（理由必填）")
    public Result<ReleaseResponse> reject(
            @PathVariable long id, @RequestBody RejectReleaseRequest request) {
        return Result.success(ReleaseResponse.from(commandService.reject(
                TenantContext.requireId(),
                id,
                request.reason(),
                operatorResolver.resolve(),
                Instant.now())));
    }

    /**
     * 取消（端点 15 —— ⚠️ `RUNNING` → 409）。
     *
     * @param id 发布标识
     * @return 发布
     */
    @PostMapping("/{id}/cancel")
    @RequiresPermission("deployment:release:operate")
    @Operation(summary = "取消发布（仅待审批 / 已批准；执行中不能取消）")
    public Result<ReleaseResponse> cancel(@PathVariable long id) {
        return Result.success(ReleaseResponse.from(commandService.cancel(
                TenantContext.requireId(), id, operatorResolver.resolve(), Instant.now())));
    }

    /**
     * 开始执行（端点 16 —— **202 即返**）。
     *
     * @param id        发布标识
     * @param confirmed 二次确认（缺 → 428）
     * @return 发布（`RUNNING`）
     */
    @PostMapping("/{id}/start")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @RequiresPermission("deployment:release:operate")
    @Operation(summary = "开始执行（⚠️ 高危；202 即返 —— 执行在专用线程）")
    public Result<ReleaseResponse> start(
            @PathVariable long id, @RequestParam(required = false) Boolean confirmed) {
        return Result.success(ReleaseResponse.from(orchestrationService.start(
                TenantContext.requireId(), id, confirmed, Instant.now())));
    }

    /**
     * 发起回滚（端点 17 —— 201 **新发布**）。
     *
     * @param id        被回滚的发布
     * @param confirmed 二次确认（缺 → 428）
     * @return 新发布
     */
    @PostMapping("/{id}/rollback")
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("deployment:release:operate")
    @Operation(summary = "发起回滚（⚠️ 高危；返回一次新发布，原单保持原状态）")
    public Result<ReleaseResponse> rollback(
            @PathVariable long id, @RequestParam(required = false) Boolean confirmed) {
        return Result.success(ReleaseResponse.from(orchestrationService.rollback(
                TenantContext.requireId(), id, confirmed, operatorResolver.resolve(), Instant.now())));
    }
}
