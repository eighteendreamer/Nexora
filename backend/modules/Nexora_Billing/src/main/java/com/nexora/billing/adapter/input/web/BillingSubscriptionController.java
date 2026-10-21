package com.nexora.billing.adapter.input.web;

import com.nexora.billing.application.BillingQueryService;
import com.nexora.billing.application.BillingRequests;
import com.nexora.billing.application.BillingViews;
import com.nexora.billing.application.InvoiceCommandService;
import com.nexora.billing.application.SubscriptionCommandService;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
 * 订阅端点（{@code 04} §2.2 的 4 条 + §2.3 的出账）。
 *
 * <h2>⚠️ 出账挂在 {@code /subscriptions/{id}/invoices} 下</h2>
 * <p>因为账期的<b>唯一来源</b>是订阅的 {@code currentPeriodStart/End} ——
 * 让调用方自己传账期就等于允许「给同一周期开两张不同金额的账单」。
 *
 * <h2>⚠️ 出账是<b>幂等</b>的（同周期返回已有那张，200）</h2>
 * <p>不是 409：重复点击「生成账单」不该报错，它应该告诉人「已经有了」。
 * 用 {@code ResponseEntity} 区分 201 / 200 —— 只靠 body 里的 {@code created} 不够，
 * 因为 201 与 200 是**契约的一部分**（{@code 04} §2.3 #11）。
 */
@Tag(name = "计费订阅", description = "当前订阅 / 历史 / 改订 / 取消 / 出账")
@RestController
@RequestMapping("/api/v1/billing")
public class BillingSubscriptionController {

    private final BillingQueryService queryService;

    private final SubscriptionCommandService subscriptionService;

    private final InvoiceCommandService invoiceService;

    /**
     * 构造。
     *
     * @param queryService        读服务
     * @param subscriptionService 订阅写服务
     * @param invoiceService      出账服务
     */
    public BillingSubscriptionController(
            BillingQueryService queryService,
            SubscriptionCommandService subscriptionService,
            InvoiceCommandService invoiceService) {
        this.queryService = queryService;
        this.subscriptionService = subscriptionService;
        this.invoiceService = invoiceService;
    }

    /**
     * 当前活跃订阅（端点 6 —— ⚠️ 没有 → 200 + {@code null}，不是 404）。
     *
     * @return 订阅或 {@code null}
     */
    @GetMapping("/subscription")
    @RequiresPermission("billing:view")
    @Operation(summary = "当前活跃订阅（⚠️ 没有订阅返回 200 + null —— 新租户是正常状态）")
    public Result<BillingViews.SubscriptionView> current() {
        return Result.success(queryService.currentSubscription(TenantContext.requireId())
                .orElse(null));
    }

    /**
     * 订阅历史（端点 9 —— 含已取消 / 已到期）。
     *
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页
     */
    @GetMapping("/subscriptions")
    @RequiresPermission("billing:view")
    @Operation(summary = "订阅历史（含已取消 / 已到期）")
    public Result<PageResult<BillingViews.SubscriptionView>> history(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return Result.success(queryService.subscriptionHistory(
                TenantContext.requireId(), page, pageSize));
    }

    /**
     * 建订阅（端点 7 —— 201；⚠️ 已有活跃 → 409）。
     *
     * @param request 请求
     * @return 订阅
     */
    @PostMapping("/subscriptions")
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("billing:manage")
    @Operation(summary = "建订阅（⚠️ 高危：开始计费；⚠️ 已有活跃订阅 → 409）")
    public Result<BillingViews.SubscriptionView> subscribe(
            @RequestBody BillingRequests.SaveSubscription request) {
        return Result.success(subscriptionService.create(
                TenantContext.requireId(), request.planId(), request.confirmed(), Instant.now()));
    }

    /**
     * 改订阅（端点 8 —— `action` 三选一）。
     *
     * @param id      标识
     * @param request 请求（`action` / `version` / `confirmed` 必填）
     * @return 订阅
     */
    @PatchMapping("/subscriptions/{id}")
    @RequiresPermission("billing:manage")
    @Operation(summary = "改订 / 取消 / 到期（`action` = CHANGE_PLAN | CANCEL | EXPIRE）")
    public Result<BillingViews.SubscriptionView> update(
            @PathVariable long id, @RequestBody BillingRequests.UpdateSubscription request) {
        return Result.success(subscriptionService.update(
                TenantContext.requireId(), id, request.action(), request.newPlanId(),
                request.version(), request.confirmed(), Instant.now()));
    }

    /**
     * 出账（端点 11 —— ⚠️ 新出 201 / 同周期已有 200）。
     *
     * @param id      订阅标识
     * @param request 请求（`confirmed` 必填）
     * @return 201 或 200 + 账单
     */
    @PostMapping("/subscriptions/{id}/invoices")
    @RequiresPermission("billing:invoice")
    @Operation(summary = "出账（⚠️ 需 billing:invoice；同周期已出过 → 200 返回已有那张）")
    public ResponseEntity<Result<BillingViews.InvoiceView>> issue(
            @PathVariable long id,
            @RequestBody(required = false) BillingRequests.IssueInvoice request) {
        Boolean confirmed = request == null ? null : request.confirmed();
        BillingViews.IssueResult result = invoiceService.issue(
                TenantContext.requireId(), id, confirmed, Instant.now());
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(Result.success(result.invoice()));
    }
}
