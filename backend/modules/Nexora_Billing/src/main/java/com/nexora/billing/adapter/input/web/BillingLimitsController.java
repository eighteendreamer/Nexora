package com.nexora.billing.adapter.input.web;

import com.nexora.billing.application.BillingQueryService;
import com.nexora.billing.application.BillingViews;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 限额端点（{@code 04} §2.6 —— 第 21 条）。
 *
 * <h2>⚠️ 为什么需要它</h2>
 * <p>{@code 01} §十二 声明了 3 个配置键，其中 {@code grace-days.max} 在 v1
 * <b>没有任何读处</b>（没有调度器，{@code PAST_DUE → EXPIRED} 由人点）。
 * 一个「键存在、值算得出来、但没人用」的配置是<b>假接线</b> ——
 * 这个端点让它至少有<b>一个</b>真实读者，同时前端表单不必硬编码上限。
 *
 * <p>⚠️ 与 M15 / M16 / M18 的「模块前缀 + {@code /limits}」同一形状（平台既有约定）。
 * ⚠️ 写这段注释时踩过一次：javadoc 里直接写「星号斜杠 limits」会让注释**提前结束**，
 * 后面的中文被当成代码 → 编译报「需要 class/interface/enum/record」。别在里面写那两个字符。
 */
@Tag(name = "计费限额", description = "试用天数 / 宽限期 / 分页上限")
@RestController
@RequestMapping("/api/v1/billing/limits")
public class BillingLimitsController {

    private final BillingQueryService queryService;

    /**
     * 构造。
     *
     * @param queryService 读服务
     */
    public BillingLimitsController(BillingQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 本租户的三个上限。
     *
     * @return 限额
     */
    @GetMapping
    @RequiresPermission("billing:view")
    @Operation(summary = "计费限额（⚠️ 只含本租户配置的解析结果，无跨租户信息）")
    public Result<BillingViews.LimitsView> limits() {
        return Result.success(queryService.limits(TenantContext.requireId()));
    }
}
