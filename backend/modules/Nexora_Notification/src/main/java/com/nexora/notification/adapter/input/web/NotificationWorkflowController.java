package com.nexora.notification.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.notification.adapter.input.web.dto.NotificationWorkflowResponse;
import com.nexora.notification.adapter.input.web.dto.UpsertWorkflowRequest;
import com.nexora.notification.application.NotificationCommandService;
import com.nexora.notification.application.NotificationQueryService;
import com.nexora.notification.application.command.UpsertWorkflowCommand;
import com.nexora.notification.domain.model.EventCode;
import com.nexora.notification.domain.model.TemplateCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工作流端点（{@code 04-api-contract} §2.4）。
 *
 * <h2>⚠️ 用 {@code PUT} + 事件码，而不是 {@code POST} + id</h2>
 * <p>工作流的<strong>身份就是事件码</strong>（{@code uk_notification_workflow_event}）——
 * 一个事件<strong>只应有一个</strong>工作流。
 * ⚠️ 用 id 会让「同一个事件建两条」在 API 上<strong>看起来合法</strong>。
 *
 * <p>⚠️ {@code eventCode} 形如 {@code task.assigned}，<strong>含 {@code .} 不含 {@code /}</strong>，
 * 因此可以做路径变量 ✅（这一点在 {@code TemplateCode} 的注释里论证过：
 * 含 {@code /} 的取值做不了路径变量 —— M19 的 {@code ObjectKey} 就因此只能走 query）。
 */
@Tag(name = "通知工作流", description = "事件 → 模板 → 渠道")
@RestController
@RequestMapping("/api/v1/notification-workflows")
public class NotificationWorkflowController {

    private final NotificationQueryService queryService;
    private final NotificationCommandService commandService;

    /**
     * 构造。
     *
     * @param queryService   查询服务
     * @param commandService 命令服务
     */
    public NotificationWorkflowController(
            NotificationQueryService queryService, NotificationCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 工作流列表。
     *
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("notification:view")
    @Operation(summary = "工作流列表")
    public Result<PageResult<NotificationWorkflowResponse>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var slice = queryService.listWorkflows(page, pageSize);
        return Result.success(
                PageResult.of(
                        slice.items().stream().map(NotificationWorkflowResponse::from).toList(),
                        page,
                        pageSize,
                        slice.total()));
    }

    /**
     * 新建或更新工作流（<strong>按事件码 upsert</strong>）。
     *
     * <p>⚠️ 新建时<strong>不要</strong>传 {@code version}（传了说明调用方以为它在改一条已存在的记录）。
     *
     * @param eventCode 事件码（<strong>身份</strong>）
     * @param request   请求
     * @return 工作流
     */
    @PutMapping("/{eventCode}")
    @RequiresPermission("notification:template:manage")
    @Operation(summary = "新建或更新工作流（按事件码 upsert）")
    public Result<NotificationWorkflowResponse> upsert(
            @PathVariable String eventCode, @Valid @RequestBody UpsertWorkflowRequest request) {
        return Result.success(
                NotificationWorkflowResponse.from(
                        commandService.upsertWorkflow(
                                new UpsertWorkflowCommand(
                                        new EventCode(eventCode),
                                        new TemplateCode(request.templateCode()),
                                        request.channels(),
                                        request.enabled(),
                                        request.recipientUserIds(),
                                        request.version()))));
    }
}
