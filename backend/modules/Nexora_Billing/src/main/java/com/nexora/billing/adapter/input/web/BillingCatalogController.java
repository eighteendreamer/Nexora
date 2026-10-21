package com.nexora.billing.adapter.input.web;

import com.nexora.billing.application.BillingQueryService;
import com.nexora.billing.application.BillingRequests;
import com.nexora.billing.application.BillingViews;
import com.nexora.billing.application.CatalogCommandService;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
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
 * 商品 / 套餐 / 券端点（{@code 04} §2.1 的 5 条 + §2.5 的券列表）。
 *
 * <h2>⚠️ 商品与套餐是<b>平台级</b>资产，不分租户</h2>
 * <p>它们描述「卖什么、多少钱」，对所有租户相同。因此这里的写操作<b>不带</b>
 * {@code tenantId} —— 但<b>仍然</b>要 {@code billing:manage}：
 * 一个租户管理员改价，影响的是所有租户看到的价目表（{@code 05} §一）。
 *
 * <h2>⚠️ 改套餐<b>带价即 409</b></h2>
 * <p>见 {@link CatalogCommandService#updatePlan}：忽略价字段会让前端以为改成功了。
 */
@Tag(name = "计费商品与套餐", description = "平台级价目表 + 优惠券")
@RestController
@RequestMapping("/api/v1/billing")
public class BillingCatalogController {

    private final BillingQueryService queryService;

    private final CatalogCommandService commandService;

    /**
     * 构造。
     *
     * @param queryService   读服务
     * @param commandService 写服务
     */
    public BillingCatalogController(
            BillingQueryService queryService, CatalogCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 商品列表（端点 1 —— 平台级，不分页）。
     *
     * @return 列表
     */
    @GetMapping("/products")
    @RequiresPermission("billing:view")
    @Operation(summary = "商品列表（⚠️ 平台级：所有租户看到同一份）")
    public Result<List<BillingViews.ProductView>> products() {
        return Result.success(queryService.products());
    }

    /**
     * 建商品（端点 2 —— 201）。
     *
     * @param request 请求（`confirmed` 必填）
     * @return 商品
     */
    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("billing:manage")
    @Operation(summary = "建商品（⚠️ 高危：改了所有租户看到的商品目录）")
    public Result<BillingViews.ProductView> createProduct(
            @RequestBody BillingRequests.SaveProduct request) {
        return Result.success(commandService.createProduct(request, Instant.now()));
    }

    /**
     * 套餐列表（端点 3 —— 含停用的）。
     *
     * @param productId 商品（可空 = 全部）
     * @return 列表
     */
    @GetMapping("/plans")
    @RequiresPermission("billing:view")
    @Operation(summary = "套餐列表（含停用的 —— 前端要能显示「已停用」而不是「不见了」）")
    public Result<List<BillingViews.PlanView>> plans(
            @RequestParam(required = false) Long productId) {
        return Result.success(queryService.plans(productId));
    }

    /**
     * 建套餐（端点 4 —— 201）。
     *
     * @param request 请求（`confirmed` 必填）
     * @return 套餐
     */
    @PostMapping("/plans")
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("billing:manage")
    @Operation(summary = "建套餐（⚠️ 高危：定价；⚠️ 建后价格不可改，调价请新建）")
    public Result<BillingViews.PlanView> createPlan(@RequestBody BillingRequests.SavePlan request) {
        return Result.success(commandService.createPlan(request, Instant.now()));
    }

    /**
     * 改套餐（端点 5 —— ⚠️ 带价即 409）。
     *
     * @param id      标识
     * @param request 请求（`version` / `confirmed` 必填）
     * @return 套餐
     */
    @PatchMapping("/plans/{id}")
    @RequiresPermission("billing:manage")
    @Operation(summary = "改套餐（只能改名/描述/启停；⚠️ 请求里带 priceMinor/currency/billingPeriod → 409）")
    public Result<BillingViews.PlanView> updatePlan(
            @PathVariable long id, @RequestBody BillingRequests.UpdatePlan request) {
        return Result.success(commandService.updatePlan(id, request, Instant.now()));
    }

    /**
     * 券列表（端点 19 —— 平台级）。
     *
     * @return 列表
     */
    @GetMapping("/coupons")
    @RequiresPermission("billing:view")
    @Operation(summary = "优惠券列表（平台级）")
    public Result<List<BillingViews.CouponView>> coupons() {
        return Result.success(queryService.coupons());
    }

    /**
     * 建优惠券（端点 23 —— 201）。
     *
     * <h2>⚠️ 为什么这条端点必须存在</h2>
     * <p>「用券」端点（{@code POST /billing/invoices/{id}/coupon}）早就有了，
     * 但**没有任何入口能建出一张券** —— 于是 {@code CatalogCommandService.createCoupon}
     * 是零调用方，功能整体不可用（`MEMORY.md` 1.8④：零调用方先问设计要不要；
     * 这里设计明确要「一次性兑换 + 单券」，所以缺的是入口，不是能力）。
     *
     * <p>⚠️ 需要 {@code billing:manage}（不是 {@code invoice}）：建券是**改商业条款**
     * （决定谁能便宜多少），与「对某张账单用券」是两个危险面。
     *
     * @param request 请求（`confirmed` 必填）
     * @return 券
     */
    @PostMapping("/coupons")
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("billing:manage")
    @Operation(summary = "建优惠券（⚠️ 高危：改商业条款；⚠️ 百分比券建议配封顶）")
    public Result<BillingViews.CouponView> createCoupon(
            @RequestBody BillingRequests.SaveCoupon request) {
        return Result.success(commandService.createCoupon(request, Instant.now()));
    }
}
