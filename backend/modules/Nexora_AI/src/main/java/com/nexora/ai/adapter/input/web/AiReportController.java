package com.nexora.ai.adapter.input.web;

import com.nexora.ai.application.AiRequests;
import com.nexora.ai.application.AiViews;
import com.nexora.ai.application.ReportDraftCommandService;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI Report 端点（{@code 04} §2.4 的端点 13）。
 *
 * <h2>⚠️ 只有一条端点，且<b>不落库</b></h2>
 * <p>草稿的归宿是 M18 的新建数据集表单（`07` §五）。在 M22 里存一份会立刻产生
 * 「草稿存在哪、谁能看、什么时候清理」三个新问题，而它没有任何长期价值（D2211）。
 */
@Tag(name = "AI 报表草稿", description = "自然语言 → 数据集/维度/度量/图表草稿（不落库）")
@RestController
@RequestMapping("/api/v1/ai/reports")
public class AiReportController {

    private final ReportDraftCommandService commandService;

    /**
     * 构造。
     *
     * @param commandService 写服务
     */
    public AiReportController(ReportDraftCommandService commandService) {
        this.commandService = commandService;
    }

    /**
     * 起草（端点 13 —— 201）。
     *
     * @param request 请求
     * @return 草稿 + 调用标识
     */
    @PostMapping("/drafts")
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("ai:invoke")
    @Operation(summary = "起草报表（⚠️ 返回草稿供前端预填 M18 表单；草稿不落库）")
    public Result<AiViews.ReportDraftView> draft(
            @RequestBody AiRequests.DraftReport request) {
        return Result.success(commandService.draft(
                TenantContext.requireId(), request, Instant.now()));
    }
}
