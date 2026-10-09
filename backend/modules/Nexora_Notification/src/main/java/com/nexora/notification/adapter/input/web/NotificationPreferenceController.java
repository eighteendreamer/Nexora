package com.nexora.notification.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.notification.adapter.input.web.dto.MyPreferencesResponse;
import com.nexora.notification.adapter.input.web.dto.ReplacePreferencesRequest;
import com.nexora.notification.application.NotificationCommandService;
import com.nexora.notification.application.NotificationQueryService;
import com.nexora.notification.application.command.ReplacePreferencesCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 偏好端点（{@code 04-api-contract} §2.6）—— <strong>只能改自己的</strong>。
 *
 * <h2>⚠️ 它与收件箱的区别：<u>要不要权限点</u></h2>
 * <p>收件箱<strong>没有</strong>权限点（谁都必须能看自己的通知，<strong>没有可收紧的余地</strong>）；
 * 而偏好<strong>有</strong>（{@code notification:preference}）——
 * 因为<strong>租户可能因合规要求禁止关掉某些通知</strong>（如审计通知），
 * 也就是<strong>有可收紧的余地</strong>（{@code 05-permission-matrix}）。
 *
 * <h2>⚠️ 用 {@code PUT} 而不是 {@code PATCH}（整体替换）</h2>
 * <p>逐条改的话，「<strong>删除一条</strong>」与「<strong>没这条</strong>」无法区分 ——
 * 而两者语义完全不同（前者是「用默认值」，后者是「不存在」）。
 * ⚠️ 因此「取消勾选」必须<strong>显式</strong>发出 {@code enabled = false}。
 */
@Tag(name = "通知偏好", description = "自己的通知偏好（整体替换）")
@RestController
@RequestMapping("/api/v1/notification-preferences")
public class NotificationPreferenceController {

    private final NotificationQueryService queryService;
    private final NotificationCommandService commandService;

    /**
     * 构造。
     *
     * @param queryService   查询服务
     * @param commandService 命令服务
     */
    public NotificationPreferenceController(
            NotificationQueryService queryService, NotificationCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 查自己的偏好。
     *
     * <p>⚠️ 响应里的 {@code defaultEnabled} 恒为 {@code true} ——
     * 「不在列表里的组合 = 默认开启」这条规则<strong>必须回显</strong>，
     * 否则界面只能猜，而猜错的表现是「用户以为关掉了某个渠道、其实没有」。
     *
     * @return 偏好
     */
    @GetMapping
    @RequiresPermission("notification:preference")
    @Operation(summary = "查自己的通知偏好")
    public Result<MyPreferencesResponse> get() {
        return Result.success(MyPreferencesResponse.from(queryService.myPreferences()));
    }

    /**
     * 整体替换自己的偏好。
     *
     * @param request 请求（完整清单）
     * @return 写入的行数
     */
    @PutMapping
    @RequiresPermission("notification:preference")
    @Operation(summary = "整体替换自己的通知偏好")
    public Result<Integer> replace(@Valid @RequestBody ReplacePreferencesRequest request) {
        List<ReplacePreferencesCommand.Item> items =
                request.items().stream()
                        .map(
                                item ->
                                        new ReplacePreferencesCommand.Item(
                                                item.channel(), item.category(), item.enabled()))
                        .toList();
        return Result.success(commandService.replacePreferences(new ReplacePreferencesCommand(items)));
    }
}
