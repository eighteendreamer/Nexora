package com.nexora.billing.adapter.input.web;

import com.nexora.billing.application.BillingQueryService;
import com.nexora.billing.application.BillingRequests;
import com.nexora.billing.application.BillingViews;
import com.nexora.billing.application.PaymentCommandService;
import com.nexora.billing.application.RefundCommandService;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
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
 * 支付与退款端点（{@code 04} §2.4 的 3 条 + §2.5 的退款）。
 *
 * <h2>⚠️⚠️ 本类里 {@code confirm} 是<b>全模块最危险的动作</b></h2>
 * <p>{@code MANUAL} 渠道没有外部凭据可核 —— {@code confirm} 等于
 * 「操作人声明钱已到账」。它必须 {@code billing:payment} + 二次确认 + 审计写金额
 * （{@code 01} D2112、{@code 05} §1.2）。
 *
 * <h2>⚠️ 退款列表挂在支付下</h2>
 * <p>因为「已退 / 可退」是<b>按一笔支付</b>算的（累计不能超过这笔支付的金额）——
 * 按租户或按账单列退款都无法回答「这笔还能退多少」（{@code 02} §6.3）。
 */
@Tag(name = "计费支付与退款", description = "发起支付 / 确认到账 / 退款")
@RestController
@RequestMapping("/api/v1/billing")
public class BillingPaymentController {

    private final BillingQueryService queryService;

    private final PaymentCommandService paymentService;

    private final RefundCommandService refundService;

    /**
     * 构造。
     *
     * @param queryService   读服务
     * @param paymentService 支付写服务
     * @param refundService  退款写服务
     */
    public BillingPaymentController(
            BillingQueryService queryService,
            PaymentCommandService paymentService,
            RefundCommandService refundService) {
        this.queryService = queryService;
        this.paymentService = paymentService;
        this.refundService = refundService;
    }

    /**
     * 发起支付（端点 13 —— 201；⚠️ 只能对 {@code OPEN} 账单）。
     *
     * @param id      账单标识
     * @param request 请求（`provider` 可空 → `MANUAL`）
     * @return 支付
     */
    @PostMapping("/invoices/{id}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("billing:payment")
    @Operation(summary = "发起支付（⚠️ 需 billing:payment；⚠️ 只对 OPEN 账单，DRAFT/PAID → 409）")
    public Result<BillingViews.PaymentView> createPayment(
            @PathVariable long id, @RequestBody BillingRequests.CreatePayment request) {
        return Result.success(paymentService.create(
                TenantContext.requireId(), id, request.provider(), request.confirmed(),
                Instant.now()));
    }

    /**
     * 支付尝试列表（端点 15）。
     *
     * @param invoiceId 账单
     * @return 列表
     */
    @GetMapping("/payments")
    @RequiresPermission("billing:view")
    @Operation(summary = "某账单的支付尝试（含失败 / 取消 —— 要能看到「试过几次」）")
    public Result<List<BillingViews.PaymentView>> payments(@RequestParam long invoiceId) {
        return Result.success(queryService.payments(TenantContext.requireId(), invoiceId));
    }

    /**
     * 确认 / 失败 / 取消（端点 14 —— ⚠️ 本模块最危险的动作）。
     *
     * @param id      支付标识
     * @param request 请求（`action` / `confirmed` 必填；`FAIL` 要 `reason`）
     * @return 支付
     */
    @PatchMapping("/payments/{id}")
    @RequiresPermission("billing:payment")
    @Operation(summary = "确认到账 / 标记失败 / 取消（⚠️⚠️ confirm = 声明「钱已到账」，MANUAL 下无外部凭据）")
    public Result<BillingViews.PaymentView> updatePayment(
            @PathVariable long id, @RequestBody BillingRequests.UpdatePayment request) {
        return Result.success(paymentService.update(
                TenantContext.requireId(), id, request.action(), request.reason(),
                request.confirmed(), Instant.now()));
    }

    /**
     * 某支付的退款记录（端点 22 —— 「已退 / 可退」的来源）。
     *
     * @param id 支付标识
     * @return 列表
     */
    @GetMapping("/payments/{id}/refunds")
    @RequiresPermission("billing:view")
    @Operation(summary = "某支付的退款记录（前端据此算「已退 / 可退」）")
    public Result<List<BillingViews.RefundView>> refunds(@PathVariable long id) {
        return Result.success(queryService.refunds(TenantContext.requireId(), id));
    }

    /**
     * 发起退款（端点 16 —— 201；`reason` 必填）。
     *
     * @param id      支付标识
     * @param request 请求（`amountMinor` / `reason` / `confirmed` 必填）
     * @return 退款
     */
    @PostMapping("/payments/{id}/refunds")
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("billing:payment")
    @Operation(summary = "发起退款（⚠️ 累计不能超过该笔支付金额 → 400）")
    public Result<BillingViews.RefundView> createRefund(
            @PathVariable long id, @RequestBody BillingRequests.CreateRefund request) {
        return Result.success(refundService.create(
                TenantContext.requireId(), id, request.amountMinor(), request.reason(),
                request.confirmed(), Instant.now()));
    }
}
