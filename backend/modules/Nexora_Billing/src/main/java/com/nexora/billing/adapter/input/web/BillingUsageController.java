package com.nexora.billing.adapter.input.web;

import com.nexora.billing.application.BillingQueryService;
import com.nexora.billing.application.BillingRequests;
import com.nexora.billing.application.BillingViews;
import com.nexora.billing.application.UsageCommandService;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用量端点（{@code 04} §2.5 的 #17 / #18）。
 *
 * <h2>⚠️ 记用量<b>不二次确认</b>，但读用量要 {@code billing:view}</h2>
 * <p>写只需要「能管计费」（它不改钱）；读需要「能看计费」——
 * 两者都不是公开端点：用量数据能反推租户的业务规模。
 */
@Tag(name = "计费用量", description = "只记不扣（v1 不参与出账）")
@RestController
@RequestMapping("/api/v1/billing/usage")
public class BillingUsageController {

    private final BillingQueryService queryService;

    private final UsageCommandService commandService;

    /**
     * 构造。
     *
     * @param queryService   读服务
     * @param commandService 写服务
     */
    public BillingUsageController(
            BillingQueryService queryService, UsageCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 记一条用量（端点 17 —— 201；⚠️ 不出账）。
     *
     * @param request 请求（`metric` / `quantity` 必填）
     * @return 记录
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("billing:manage")
    @Operation(summary = "记一条用量（⚠️ 只记不扣 —— v1 不出账；因此不需要二次确认）")
    public Result<BillingViews.UsageView> record(
            @RequestBody BillingRequests.RecordUsage request) {
        return Result.success(commandService.record(
                TenantContext.requireId(), request.metric(), request.quantity(),
                request.occurredAt(), Instant.now()));
    }

    /**
     * 用量记录（端点 18 —— ⚠️ 有界）。
     *
     * @param metric 指标（可空 = 全部）
     * @param from   起始（可空）
     * @param to     截止（可空）
     * @param limit  条数（可空 → 50）
     * @return 列表（按发生时间倒序）
     */
    @GetMapping
    @RequiresPermission("billing:view")
    @Operation(summary = "用量记录（⚠️ 有界：默认 50 条、上限取配置 —— 表只增不减）")
    public Result<List<BillingViews.UsageView>> list(
            @RequestParam(required = false) String metric,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) Integer limit) {
        return Result.success(queryService.usages(
                TenantContext.requireId(), metric, from, to, limit));
    }
}
