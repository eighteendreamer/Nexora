package com.nexora.notification.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.notification.adapter.input.web.dto.CreateTemplateRequest;
import com.nexora.notification.adapter.input.web.dto.NotificationTemplateResponse;
import com.nexora.notification.adapter.input.web.dto.UpdateTemplateRequest;
import com.nexora.notification.application.NotificationCommandService;
import com.nexora.notification.application.NotificationQueryService;
import com.nexora.notification.application.command.CreateTemplateCommand;
import com.nexora.notification.application.command.UpdateTemplateCommand;
import com.nexora.notification.domain.model.TemplateCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 模板端点（{@code 04-api-contract} §2.3）。
 *
 * <h2>⚠️ 没有 {@code DELETE}</h2>
 * <p>历史通知的 {@code template_code} 指向本表 —— 删掉会让引用<strong>悬空</strong>，
 * 而「当时用的是哪个模板」正是投递日志要回答的问题（{@code 04} §六）。
 * ⚠️ <strong>本模块也没有「停用」端点</strong> —— {@code 04} §2.3 只列了 3 个端点
 * （列表 / 新建 / 更新），而「停用」这一能力<strong>在领域层存在</strong>
 * （{@code NotificationTemplate#disable}）、<strong>在接口层没有暴露</strong>。
 * ⚠️ 这一条<strong>如实登记</strong>在 {@code 04} §六，不冒充已交付。
 */
@Tag(name = "通知模板", description = "模板的列表、新建与更新")
@RestController
@RequestMapping("/api/v1/notification-templates")
public class NotificationTemplateController {

    private final NotificationQueryService queryService;
    private final NotificationCommandService commandService;

    /**
     * 构造。
     *
     * @param queryService   查询服务
     * @param commandService 命令服务
     */
    public NotificationTemplateController(
            NotificationQueryService queryService, NotificationCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 模板列表。
     *
     * @param enabledOnly 只看启用的
     * @param page        页码（从 1 开始）
     * @param pageSize    每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("notification:view")
    @Operation(summary = "模板列表")
    public Result<PageResult<NotificationTemplateResponse>> list(
            @RequestParam(defaultValue = "false") boolean enabledOnly,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var slice = queryService.listTemplates(enabledOnly, page, pageSize);
        return Result.success(
                PageResult.of(
                        slice.items().stream().map(NotificationTemplateResponse::from).toList(),
                        page,
                        pageSize,
                        slice.total()));
    }

    /**
     * 新建模板。
     *
     * @param request 请求
     * @return 模板
     */
    @PostMapping
    @RequiresPermission("notification:template:manage")
    @Operation(summary = "新建模板")
    public Result<NotificationTemplateResponse> create(
            @Valid @RequestBody CreateTemplateRequest request) {
        return Result.success(
                NotificationTemplateResponse.from(
                        commandService.createTemplate(
                                new CreateTemplateCommand(
                                        new TemplateCode(request.code()),
                                        request.title(),
                                        request.body()))));
    }

    /**
     * 更新模板（⚠️ <strong>不能改模板码</strong>）。
     *
     * @param id      模板标识
     * @param request 请求
     * @return 模板
     */
    @PatchMapping("/{id}")
    @RequiresPermission("notification:template:manage")
    @Operation(summary = "更新模板（含 version 乐观锁）")
    public Result<NotificationTemplateResponse> update(
            @PathVariable long id, @Valid @RequestBody UpdateTemplateRequest request) {
        return Result.success(
                NotificationTemplateResponse.from(
                        commandService.updateTemplate(
                                id,
                                new UpdateTemplateCommand(
                                        request.title(),
                                        request.body(),
                                        request.enabled(),
                                        request.version()))));
    }
}
