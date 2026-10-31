package com.nexora.notification.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.notification.adapter.input.web.dto.NotificationProviderResponse;
import com.nexora.notification.adapter.input.web.dto.SaveProviderRequest;
import com.nexora.notification.application.NotificationCommandService;
import com.nexora.notification.application.NotificationQueryService;
import com.nexora.notification.application.command.SaveProviderCommand;
import com.nexora.notification.domain.model.NotificationChannel;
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
 * Provider 端点（{@code 04-api-contract} §2.5）。
 *
 * <h2>⚠️⚠️ 两个写端点是<u>高危</u></h2>
 * <p>改 Provider 等于<strong>改投递目标</strong>：把 SMTP 指向攻击者的服务器，
 * 就能收到本平台发出的<strong>所有邮件</strong>。因此：
 * <ul>
 *   <li>权限点是 {@code notification:provider:manage}（⚠️ <strong>普通成员没有</strong>）；</li>
 *   <li>必须带 {@code confirmed: true}（{@code CommandSupport.requireConfirmed} → 428）；</li>
 *   <li>审计记 {@code highRisk = true}。</li>
 * </ul>
 *
 * <h2>⚠️ 响应里<u>不回显</u>凭据引用</h2>
 * <p>只回显 {@code hasCredentialRef}（是否存在）——
 * {@code credentialRef} 虽然只是个<strong>键名</strong>，但泄露它等于告诉攻击者
 * 「<strong>去哪里取</strong>」（{@code 04} §3.3）。
 */
@Tag(name = "通知 Provider", description = "投递渠道的配置（⚠️ 高危）")
@RestController
@RequestMapping("/api/v1/notification-providers")
public class NotificationProviderController {

    private final NotificationQueryService queryService;
    private final NotificationCommandService commandService;

    /**
     * 构造。
     *
     * @param queryService   查询服务
     * @param commandService 命令服务
     */
    public NotificationProviderController(
            NotificationQueryService queryService, NotificationCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * Provider 列表（⚠️ <strong>不含凭据</strong>）。
     *
     * @param channel  渠道过滤，可为 {@code null}
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("notification:view")
    @Operation(summary = "Provider 列表（不含凭据）")
    public Result<PageResult<NotificationProviderResponse>> list(
            @RequestParam(required = false) String channel,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        NotificationChannel parsed = channel == null ? null : NotificationChannel.parse(channel);
        var slice = queryService.listProviders(parsed, page, pageSize);
        return Result.success(
                PageResult.of(
                        slice.items().stream().map(NotificationProviderResponse::from).toList(),
                        page,
                        pageSize,
                        slice.total()));
    }

    /**
     * 新建 Provider（⚠️ <strong>高危</strong>）。
     *
     * @param request 请求（⚠️ 必须带 {@code confirmed = true}）
     * @return Provider
     */
    @PostMapping
    @RequiresPermission("notification:provider:manage")
    @Operation(summary = "新建 Provider（⚠️ 高危，需二次确认）")
    public Result<NotificationProviderResponse> create(
            @Valid @RequestBody SaveProviderRequest request) {
        return Result.success(
                NotificationProviderResponse.from(
                        commandService.createProvider(
                                new SaveProviderCommand(
                                        NotificationChannel.parse(request.channel()),
                                        request.code(),
                                        request.config(),
                                        request.credentialRef(),
                                        request.enabled(),
                                        request.confirmed(),
                                        request.version(),
                                        request.secret()))));
    }

    /**
     * 更新 Provider（⚠️ <strong>高危</strong>）。
     *
     * <p>⚠️ 请求体里的 {@code channel} 与 {@code code} 会被<strong>忽略</strong> ——
     * 它们是本 Provider 的身份（{@code uk_notification_provider_code}）。
     *
     * @param id      Provider 标识
     * @param request 请求（⚠️ 必须带 {@code confirmed = true}）
     * @return Provider
     */
    @PatchMapping("/{id}")
    @RequiresPermission("notification:provider:manage")
    @Operation(summary = "更新 Provider（⚠️ 高危，需二次确认）")
    public Result<NotificationProviderResponse> update(
            @PathVariable long id, @Valid @RequestBody SaveProviderRequest request) {
        return Result.success(
                NotificationProviderResponse.from(
                        commandService.updateProvider(
                                id,
                                new SaveProviderCommand(
                                        NotificationChannel.parse(request.channel()),
                                        request.code(),
                                        request.config(),
                                        request.credentialRef(),
                                        request.enabled(),
                                        request.confirmed(),
                                        request.version(),
                                        request.secret()))));
    }
}
