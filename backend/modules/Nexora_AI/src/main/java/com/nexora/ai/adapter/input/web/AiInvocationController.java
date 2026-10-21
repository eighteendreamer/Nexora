package com.nexora.ai.adapter.input.web;

import com.nexora.ai.application.AiQueryService;
import com.nexora.ai.application.AiViews;
import com.nexora.ai.domain.model.InvocationPurpose;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 调用记录端点（{@code 04} §2.5 的端点 14）。
 *
 * <p>⚠️ 它回答「花了多少、慢在哪、失败原因」——而「谁发的、发给了谁」在审计里
 * （`06` §3.1 的两处分工）。
 */
@Tag(name = "AI 调用记录", description = "token 用量 / 延迟 / 错误码")
@RestController
@RequestMapping("/api/v1/ai/invocations")
public class AiInvocationController {

    private final AiQueryService queryService;

    /**
     * 构造。
     *
     * @param queryService 读服务
     */
    public AiInvocationController(AiQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 分页（端点 14）。
     *
     * @param purpose  用途（可空）
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页
     */
    @GetMapping
    @RequiresPermission("ai:view")
    @Operation(summary = "调用记录（⚠️ token 可能标着 estimated —— 估算值不能用来对账）")
    public Result<PageResult<AiViews.InvocationView>> list(
            @RequestParam(required = false) String purpose,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        InvocationPurpose filter = purpose == null || purpose.isBlank()
                ? null
                : InvocationPurpose.valueOf(purpose.trim().toUpperCase(java.util.Locale.ROOT));
        return Result.success(queryService.invocations(
                TenantContext.requireId(), filter, page, pageSize));
    }
}
