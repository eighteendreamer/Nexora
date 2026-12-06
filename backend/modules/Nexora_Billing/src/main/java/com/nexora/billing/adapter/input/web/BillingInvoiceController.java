package com.nexora.billing.adapter.input.web;

import com.nexora.billing.application.BillingQueryService;
import com.nexora.billing.application.BillingRequests;
import com.nexora.billing.application.BillingViews;
import com.nexora.billing.application.InvoiceCommandService;
import com.nexora.billing.domain.model.InvoiceStatus;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 账单端点（{@code 04} §2.3 的读与改 + §2.5 的用券）。
 *
 * <h2>⚠️ 账单没有「新建」端点</h2>
 * <p>账单只能由<b>出账</b>产生（{@code POST /billing/subscriptions/{id}/invoices}）——
 * 手工建一张「金额随便填」的账单会让「账单金额 = 套餐价」这条不变式失去唯一的写入点。
 *
 * <h2>⚠️ {@code PAID} 不能改回任何状态</h2>
 * <p>钱已经收了。要退钱走 {@code Refund}（那条路径有累计校验与审计）——
 * 把账单改回 {@code OPEN} 会让「已收的钱」凭空消失。
 */
@Tag(name = "计费账单", description = "账单列表 / 开单 / 作废 / 用券")
@RestController
@RequestMapping("/api/v1/billing/invoices")
public class BillingInvoiceController {

    private final BillingQueryService queryService;

    private final InvoiceCommandService commandService;

    /**
     * 构造。
     *
     * @param queryService   读服务
     * @param commandService 写服务
     */
    public BillingInvoiceController(
            BillingQueryService queryService, InvoiceCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 账单分页（端点 10）。
     *
     * @param status   账单状态过滤（可空 = 全部）
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页
     */
    @GetMapping
    @RequiresPermission("billing:view")
    @Operation(summary = "本租户账单（分页，支持按状态过滤）")
    public Result<PageResult<BillingViews.InvoiceView>> list(
            @RequestParam(required = false) InvoiceStatus status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return Result.success(
                queryService.invoices(TenantContext.requireId(), status, page, pageSize));
    }

    /**
     * 开单 / 作废（端点 12）。
     *
     * @param id      标识
     * @param request 请求（`action` / `version` / `confirmed` 必填）
     * @return 账单
     */
    @PatchMapping("/{id}")
    @RequiresPermission("billing:invoice")
    @Operation(summary = "开单 / 作废（`action` = OPEN | VOID；⚠️ PAID 不能改）")
    public Result<BillingViews.InvoiceView> updateStatus(
            @PathVariable long id, @RequestBody BillingRequests.UpdateInvoice request) {
        return Result.success(commandService.updateStatus(
                TenantContext.requireId(), id, request.action(), request.version(),
                request.confirmed(), Instant.now()));
    }

    /**
     * 用券（端点 20）。
     *
     * @param id      账单标识
     * @param request 请求（`code` / `version` / `confirmed` 必填）
     * @return 更新后的账单（`discountMinor` / `totalMinor` 已变）
     */
    @PostMapping("/{id}/coupon")
    @RequiresPermission("billing:invoice")
    @Operation(summary = "用券（⚠️ 只对 DRAFT/OPEN 有效；重复用同一张 → 409）")
    public Result<BillingViews.InvoiceView> applyCoupon(
            @PathVariable long id, @RequestBody BillingRequests.ApplyCoupon request) {
        return Result.success(commandService.applyCoupon(
                TenantContext.requireId(), id, request.code(), request.version(),
                request.confirmed(), Instant.now()));
    }
}
