package com.nexora.notification.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.tenant.TenantContext;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.notification.adapter.input.web.dto.NotificationResponse;
import com.nexora.notification.adapter.input.web.dto.SendNotificationRequest;
import com.nexora.notification.adapter.input.web.dto.UnreadCountResponse;
import com.nexora.notification.api.NotificationRequest;
import com.nexora.notification.application.NotificationCommandService;
import com.nexora.notification.application.NotificationDispatchService;
import com.nexora.notification.application.NotificationQueryService;
import com.nexora.notification.domain.model.Notification;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 收件箱与发送端点（{@code 04-api-contract} §2.1 / §2.2）。
 *
 * <h2>⚠️⚠️ 收件箱的 5 个端点<u>没有</u> {@code @RequiresPermission}</h2>
 * <p>它是<strong>登录用户的固有能力</strong>（谁都必须能看自己的通知）——
 * 做成权限点会让<strong>每个新用户</strong>都要被授予它，而
 * 「每人都有」的权限<strong>不是权限，是固有能力</strong>（{@code 04} §1.1）。
 *
 * <p>⚠️⚠️ <strong>代价（如实登记）</strong>：漏掉 {@code recipient_user_id} 过滤
 * = <strong>任何人能读全租户的通知</strong>。因此防线有两处，缺一不可：
 * <ol>
 *   <li>{@code NotificationAccessGuard.requireUserId()}（拿不到就是 401）；</li>
 *   <li>仓储 SQL 里的 {@code recipient_user_id = ?}（4 个方法各一行）。</li>
 * </ol>
 * ⚠️ 集成测试里有 6 条跨用户用例守着它（{@code NotificationPersistenceIntegrationTest} §4.2）。
 *
 * <h2>⚠️ 标记已读用 {@code POST} 而不是 {@code PATCH}</h2>
 * <p>它们<strong>不接受请求体</strong>（没有可改的字段），{@code PATCH} 语义上要求
 * 「部分修改」。⚠️ 这是<strong>动作</strong>端点，不是资源端点（{@code 04} §2.1）。
 */
@Tag(name = "通知收件箱", description = "自己的通知列表、已读、未读数；以及手动发送")
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationInboxController {

    private final NotificationQueryService queryService;
    private final NotificationCommandService commandService;
    private final NotificationDispatchService dispatchService;
    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造。
     *
     * @param queryService     查询服务
     * @param commandService   命令服务
     * @param dispatchService  编排服务（手动发送）
     * @param operatorResolver 当前操作人解析器（Core）
     */
    public NotificationInboxController(
            NotificationQueryService queryService,
            NotificationCommandService commandService,
            NotificationDispatchService dispatchService,
            CurrentOperatorResolver operatorResolver) {
        this.queryService = queryService;
        this.commandService = commandService;
        this.dispatchService = dispatchService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 收件箱列表（<strong>只返回自己的</strong>）。
     *
     * @param unreadOnly 只看未读
     * @param page       页码（从 1 开始）
     * @param pageSize   每页条数
     * @return 分页结果
     */
    @GetMapping
    @Operation(summary = "我的通知列表")
    public Result<PageResult<NotificationResponse>> list(
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var slice = queryService.listInbox(unreadOnly, page, pageSize);
        return Result.success(
                PageResult.of(
                        slice.items().stream().map(NotificationResponse::from).toList(),
                        page,
                        pageSize,
                        slice.total()));
    }

    /**
     * 未读数（顶栏红点）。
     *
     * @return 未读条数
     */
    @GetMapping("/unread-count")
    @Operation(summary = "我的未读数（顶栏红点）")
    public Result<UnreadCountResponse> unreadCount() {
        return Result.success(new UnreadCountResponse(queryService.unreadCount()));
    }

    /**
     * 通知详情（<strong>只能看自己的</strong>）。
     *
     * @param id 通知标识
     * @return 通知
     */
    @GetMapping("/{id}")
    @Operation(summary = "我的通知详情")
    public Result<NotificationResponse> detail(@PathVariable long id) {
        return Result.success(NotificationResponse.from(queryService.detail(id)));
    }

    /**
     * 标记已读（<strong>幂等</strong>）。
     *
     * @param id 通知标识
     * @return 空结果
     */
    @PostMapping("/{id}/read")
    @Operation(summary = "标记已读（幂等）")
    public Result<Void> markRead(@PathVariable long id) {
        commandService.markRead(id);
        return Result.success();
    }

    /**
     * 全部已读（<strong>只影响自己</strong>）。
     *
     * @return 空结果
     */
    @PostMapping("/read-all")
    @Operation(summary = "全部标记已读")
    public Result<Void> markAllRead() {
        commandService.markAllRead();
        return Result.success();
    }

    /**
     * 手动发一条通知（运维 / 调试用）。
     *
     * <p>⚠️ 它走的是<strong>同一个编排服务</strong>（{@link NotificationDispatchService}）——
     * 而不是 {@code NotificationFacade}：门面的职责是「给其它模块用的入口」，
     * 而这里是本模块自己的 HTTP 入口（两者都会得到同一个操作人，
     * 但让控制器绕一层门面只会让「谁在调用」更难看清）。
     *
     * <p>⚠️ <strong>需要 {@code notification:send}</strong>：它能让任意收件人收到任意内容。
     *
     * @param request 请求
     * @return 通知
     */
    @PostMapping("/send")
    @RequiresPermission("notification:send")
    @Operation(summary = "手动发一条通知（运维/调试）")
    public Result<NotificationResponse> send(@Valid @RequestBody SendNotificationRequest request) {
        NotificationRequest facadeRequest =
                new NotificationRequest(
                        request.recipientUserId(),
                        request.templateCode(),
                        request.variables() == null ? Map.of() : request.variables(),
                        request.channels() == null ? List.of() : request.channels());
        Notification sent =
                dispatchService.send(
                        TenantContext.requireId(), operatorResolver.resolve(), facadeRequest);
        return Result.success(NotificationResponse.from(sent));
    }
}
