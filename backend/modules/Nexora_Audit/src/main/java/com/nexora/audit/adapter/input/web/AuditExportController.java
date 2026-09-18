package com.nexora.audit.adapter.input.web;

import com.nexora.audit.adapter.input.web.dto.ExportAuditRequest;
import com.nexora.audit.application.AuditExportService;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 审计导出接口。
 *
 * <p>对应 {@code 04-api-contract.md} §7，权限见 §11。
 *
 * <p><strong>响应体直出 CSV，不是 JSON 包装</strong>：这是本模块唯一的例外。
 * 若返回下载链接，链接本身就是一条数据外带通道——一旦泄露，任何人可下载，
 * 且下载动作不再受权限校验。直出的代价是长时间占用连接，由行数上限约束。
 *
 * <p>因此本方法返回 {@code void} 并自行写响应流，不套 {@code Result}。
 *
 * <p><strong>校验必须发生在写第一个字节之前</strong>：响应一旦 flush 就无法再改成
 * JSON 错误体。本方法的 {@code setHeader} 不会提交响应（只是设置头部），
 * 而二次确认与时间窗口校验都在服务层、开写之前完成，因此校验失败时
 * 全局异常处理器仍能正常返回结构化错误。
 */
@Tag(name = "审计导出", description = "审计数据的 CSV 导出")
@RestController
@RequestMapping("/api/v1/audit")
public class AuditExportController {

    private final AuditExportService exportService;

    /**
     * 构造控制器。
     *
     * @param exportService 导出用例
     */
    public AuditExportController(AuditExportService exportService) {
        this.exportService = exportService;
    }

    /**
     * 导出审计数据为 CSV。
     *
     * @param request  导出请求
     * @param response HTTP 响应
     * @throws IOException 写响应流失败
     */
    @Operation(summary = "导出审计数据（CSV）")
    @RequiresPermission("audit:log:export")
    @PostMapping(value = "/export", produces = "text/csv;charset=UTF-8")
    public void export(
            @Valid @RequestBody ExportAuditRequest request, HttpServletResponse response)
            throws IOException {
        // 先做完所有校验再写响应头：头部发出后无法再改成 JSON 错误体
        long tenantId = TenantContext.requireId();

        response.setContentType("text/csv;charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader(
                "Content-Disposition", "attachment; filename=\"audit-export.csv\"");

        exportService.export(
                tenantId,
                request.from(),
                request.to(),
                request.toFilter(),
                Boolean.TRUE.equals(request.confirmed()),
                response.getOutputStream());
        response.flushBuffer();
    }
}
