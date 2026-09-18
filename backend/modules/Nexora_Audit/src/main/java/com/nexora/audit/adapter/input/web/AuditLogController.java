package com.nexora.audit.adapter.input.web;

import com.nexora.audit.adapter.input.web.dto.AuditLogResponse;
import com.nexora.audit.adapter.input.web.dto.AuditStatisticsResponse;
import com.nexora.audit.application.AuditQueryService;
import com.nexora.audit.domain.model.ActorType;
import com.nexora.audit.domain.model.AuditLog;
import com.nexora.audit.domain.model.AuditLogQuery;
import com.nexora.audit.domain.model.AuditResult;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 审计查询接口。
 *
 * <p>对应 {@code 04-api-contract.md} §3–§6，权限见 §11。
 *
 * <p><strong>本模块只提供读接口，不提供任何写接口</strong>：审计数据只增不改
 * （{@code 01-module-design.md} §3.2）。写入由其它模块的
 * {@code CommandSupport.audit(...)} 经事件通道进来，不经 HTTP。
 * 这是刻意的——开放一个「补写审计」的接口，等于允许篡改审计。
 *
 * <p><strong>租户标识一律取自 {@link TenantContext}</strong>（契约 §1.2 决策 D30）：
 * 做成可传入的参数会让任何持有 {@code audit:log:view} 的租户管理员读到别的租户的
 * 操作记录，而这类越权不会报错，只会静默串数据。平台级查询走
 * {@code /platform/logs}，由 {@code audit:platform:view} 单独把守。
 *
 * <p><strong>时间范围必填</strong>：审计表按时间分区，不带范围会扫全部分区。
 * 窗口宽度上限见 {@code 01-module-design.md} §4.1.5 与配置项。
 */
@Tag(name = "审计日志", description = "审计记录的查询与统计（只读）")
@RestController
@RequestMapping("/api/v1/audit")
public class AuditLogController {

    private final AuditQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param queryService 审计读用例
     */
    public AuditLogController(AuditQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 查询审计列表。
     *
     * @param from         起始时间
     * @param to           结束时间
     * @param operatorId   操作人过滤，可空
     * @param action       动作过滤，可空
     * @param actionPrefix 动作前缀过滤，可空
     * @param resourceType 资源类型过滤，可空
     * @param resourceId   资源标识过滤，可空
     * @param result       结果过滤，可空
     * @param highRisk     是否只看高危，可空
     * @param actorType    调用方类型过滤，可空
     * @param traceId      链路标识过滤，可空
     * @param page         页码
     * @param pageSize     每页条数
     * @return 分页结果
     */
    @Operation(summary = "查询审计列表")
    @RequiresPermission("audit:log:view")
    @GetMapping("/logs")
    public Result<PageResult<AuditLogResponse>> list(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String operatorId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String actionPrefix,
            @RequestParam(required = false) String resourceType,
            @RequestParam(required = false) String resourceId,
            @RequestParam(required = false) AuditResult result,
            @RequestParam(required = false) Boolean highRisk,
            @RequestParam(required = false) ActorType actorType,
            @RequestParam(required = false) String traceId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return toResult(
                queryService.list(
                        TenantContext.requireId(),
                        from,
                        to,
                        new AuditLogQuery.Filter(
                                operatorId,
                                action,
                                actionPrefix,
                                resourceType,
                                resourceId,
                                result,
                                highRisk,
                                actorType,
                                traceId),
                        page,
                        pageSize));
    }

    /**
     * 查询审计详情。
     *
     * @param id         审计标识
     * @param occurredAt 发生时间（定位分区所必需）
     * @return 审计记录
     */
    @Operation(summary = "查询审计详情")
    @RequiresPermission("audit:log:view")
    @GetMapping("/logs/{id}")
    public Result<AuditLogResponse> detail(
            @PathVariable long id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant occurredAt) {
        return Result.success(
                AuditLogResponse.from(queryService.detail(TenantContext.requireId(), id, occurredAt)));
    }

    /**
     * 查询登录相关审计（成功 / 失败 / 锁定）。
     *
     * @param from     起始时间
     * @param to       结束时间
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @Operation(summary = "查询登录日志")
    @RequiresPermission("audit:log:view")
    @GetMapping("/login-logs")
    public Result<PageResult<AuditLogResponse>> loginLogs(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return toResult(
                queryService.loginLogs(TenantContext.requireId(), from, to, page, pageSize));
    }

    /**
     * 查询高危操作审计。
     *
     * @param from     起始时间
     * @param to       结束时间
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @Operation(summary = "查询高危操作日志")
    @RequiresPermission("audit:log:view")
    @GetMapping("/high-risk-logs")
    public Result<PageResult<AuditLogResponse>> highRiskLogs(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return toResult(
                queryService.highRiskLogs(TenantContext.requireId(), from, to, page, pageSize));
    }

    /**
     * 查询权限拒绝与二次确认缺失的审计。
     *
     * @param from     起始时间
     * @param to       结束时间
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @Operation(summary = "查询权限拒绝日志")
    @RequiresPermission("audit:log:view")
    @GetMapping("/denied-logs")
    public Result<PageResult<AuditLogResponse>> deniedLogs(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return toResult(
                queryService.deniedLogs(TenantContext.requireId(), from, to, page, pageSize));
    }

    /**
     * 平台级审计查询（跨租户）。
     *
     * <p>与普通列表分开成独立路径与独立权限点：跨租户读取是特权操作，
     * 混在同一个接口里靠参数区分，迟早会有人传错。
     *
     * @param tenantId 租户过滤：{@code null} = 全部（含平台级）；{@code 0} = 只看平台级
     * @param from     起始时间
     * @param to       结束时间
     * @param action   动作过滤，可空
     * @param result   结果过滤，可空
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @Operation(summary = "平台级审计查询")
    @RequiresPermission("audit:platform:view")
    @GetMapping("/platform/logs")
    public Result<PageResult<AuditLogResponse>> platformLogs(
            @RequestParam(required = false) Long tenantId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) AuditResult result,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return toResult(
                queryService.platformList(
                        tenantId,
                        from,
                        to,
                        new AuditLogQuery.Filter(
                                null, action, null, null, null, result, null, null, null),
                        page,
                        pageSize));
    }

    /**
     * 审计统计。
     *
     * @param from     起始时间
     * @param to       结束时间
     * @param topLimit Top N 的 N
     * @return 统计结果
     */
    @Operation(summary = "审计统计")
    @RequiresPermission("audit:log:view")
    @GetMapping("/statistics")
    public Result<AuditStatisticsResponse> statistics(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "10") int topLimit) {
        return Result.success(
                AuditStatisticsResponse.from(
                        queryService.statistics(TenantContext.requireId(), from, to, topLimit)));
    }

    /**
     * 把领域分页结果转成对外分页响应。
     *
     * @param slice 领域分页结果
     * @return 对外分页响应
     */
    private static Result<PageResult<AuditLogResponse>> toResult(PageSlice<AuditLog> slice) {
        return Result.success(
                PageResult.of(
                        slice.items().stream().map(AuditLogResponse::from).toList(),
                        slice.pageNumber(),
                        slice.pageSize(),
                        slice.total()));
    }
}
