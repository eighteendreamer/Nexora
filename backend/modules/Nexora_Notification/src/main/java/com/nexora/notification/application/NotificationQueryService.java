package com.nexora.notification.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.notification.domain.NotificationErrorCode;
import com.nexora.notification.domain.model.Notification;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationPreference;
import com.nexora.notification.domain.model.NotificationProvider;
import com.nexora.notification.domain.model.NotificationTemplate;
import com.nexora.notification.domain.model.NotificationWorkflow;
import com.nexora.notification.domain.repository.NotificationPreferenceRepository;
import com.nexora.notification.domain.repository.NotificationProviderRepository;
import com.nexora.notification.domain.repository.NotificationRepository;
import com.nexora.notification.domain.repository.NotificationTemplateRepository;
import com.nexora.notification.domain.repository.NotificationWorkflowRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 读服务（{@code 04-api-contract} 端点 1/2/5/7/10/12/15）。
 *
 * <h2>⚠️⚠️ 收件箱的三个读方法<u>必须</u>带当前用户</h2>
 * <p>它们调的是仓储里<strong>带 {@code recipientUserId}</strong> 的那几个方法 ——
 * ⚠️ <strong>不要</strong>用 {@code findById(tenantId, id)}（那是管理侧的读，
 * 用它会让「别人的通知」也能被读到，而<strong>不会报错</strong>）。
 *
 * <p>⚠️ 收件箱的端点<strong>没有权限点</strong>（{@code 04} §1.1）——
 * 「只能看自己的」全靠 {@link NotificationAccessGuard#requireUserId()} 与
 * 仓储的 SQL 条件这两处。
 *
 * <h2>⚠️ 管理侧的读（模板 / 工作流 / Provider）需要权限点</h2>
 * <p>它们由<strong>拦截器</strong>在进入控制器之前判定（{@code notification:view}）——
 * 本服务<strong>不再判一次</strong>，否则权限会有第二份实现。
 */
@Service
public class NotificationQueryService {

    private final NotificationRepository notificationRepository;
    private final NotificationTemplateRepository templateRepository;
    private final NotificationWorkflowRepository workflowRepository;
    private final NotificationProviderRepository providerRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final NotificationAccessGuard guard;

    /**
     * 构造。
     *
     * @param notificationRepository 通知仓储
     * @param templateRepository     模板仓储
     * @param workflowRepository     工作流仓储
     * @param providerRepository     Provider 仓储
     * @param preferenceRepository   偏好仓储
     * @param guard                  上下文守卫
     */
    public NotificationQueryService(
            NotificationRepository notificationRepository,
            NotificationTemplateRepository templateRepository,
            NotificationWorkflowRepository workflowRepository,
            NotificationProviderRepository providerRepository,
            NotificationPreferenceRepository preferenceRepository,
            NotificationAccessGuard guard) {
        this.notificationRepository = notificationRepository;
        this.templateRepository = templateRepository;
        this.workflowRepository = workflowRepository;
        this.providerRepository = providerRepository;
        this.preferenceRepository = preferenceRepository;
        this.guard = guard;
    }

    // ── 收件箱（**自己的**，无权限点）──────────────────────────────

    /**
     * 收件箱列表（<strong>只返回自己的</strong>）。
     *
     * @param unreadOnly 只看未读
     * @param page       页码（从 1 开始）
     * @param pageSize   每页条数
     * @return 分页结果
     * @throws NexoraException 未登录（401）
     */
    @Transactional(readOnly = true)
    public PageSlice<Notification> listInbox(boolean unreadOnly, int page, int pageSize) {
        return notificationRepository.listInbox(
                guard.tenantId(), guard.requireUserId(), unreadOnly, page, pageSize);
    }

    /**
     * 收件箱详情（<strong>只能看自己的</strong>）。
     *
     * <p>⚠️ 不属于自己时<strong>返回 404</strong>（不是 403）——
     * 403 会外泄「这条通知存在」（{@code MEMORY.md} 4.10）。
     *
     * @param id 通知标识
     * @return 通知
     * @throws NexoraException 不存在或不属于自己（404）／未登录（401）
     */
    @Transactional(readOnly = true)
    public Notification detail(long id) {
        return notificationRepository
                .findByIdForRecipient(guard.tenantId(), guard.requireUserId(), id)
                .orElseThrow(
                        () ->
                                new NexoraException(
                                        NotificationErrorCode.NOTIFICATION_NOT_FOUND,
                                        "通知不存在：" + id));
    }

    /**
     * 未读数（顶栏红点，<strong>只算自己的</strong>）。
     *
     * @return 未读条数
     * @throws NexoraException 未登录（401）
     */
    @Transactional(readOnly = true)
    public long unreadCount() {
        return notificationRepository.countUnread(guard.tenantId(), guard.requireUserId());
    }

    // ── 管理侧（需要 `notification:view`）─────────────────────────

    /**
     * 模板列表。
     *
     * @param enabledOnly 只看启用的
     * @param page        页码（从 1 开始）
     * @param pageSize    每页条数
     * @return 分页结果
     */
    @Transactional(readOnly = true)
    public PageSlice<NotificationTemplate> listTemplates(
            boolean enabledOnly, int page, int pageSize) {
        return templateRepository.list(guard.tenantId(), enabledOnly, page, pageSize);
    }

    /**
     * 模板详情。
     *
     * @param id 模板标识
     * @return 模板
     * @throws NexoraException 不存在或不属于本租户（404）
     */
    @Transactional(readOnly = true)
    public NotificationTemplate templateDetail(long id) {
        return templateRepository
                .findById(guard.tenantId(), id)
                .orElseThrow(
                        () ->
                                new NexoraException(
                                        NotificationErrorCode.NOTIFICATION_TEMPLATE_NOT_FOUND,
                                        "模板不存在：" + id));
    }

    /**
     * 工作流列表。
     *
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @Transactional(readOnly = true)
    public PageSlice<NotificationWorkflow> listWorkflows(int page, int pageSize) {
        return workflowRepository.list(guard.tenantId(), page, pageSize);
    }

    /**
     * Provider 列表。
     *
     * <p>⚠️ <strong>不含凭据</strong> —— 只回显 {@code credentialRef} <strong>是否存在</strong>，
     * 不回显它的值（{@code 04} §3.3：虽然它只是个键名，但泄露它等于告诉攻击者「去哪里取」）。
     * ⚠️ 本方法返回<strong>领域对象</strong>，凭据的裁剪在 <strong>DTO 层</strong>做 ——
     * 这里再裁一次会有第二份「什么算凭据」的实现。
     *
     * @param channel  渠道过滤，可为 {@code null}
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @Transactional(readOnly = true)
    public PageSlice<NotificationProvider> listProviders(
            NotificationChannel channel, int page, int pageSize) {
        return providerRepository.list(guard.tenantId(), channel, page, pageSize);
    }

    // ── 偏好（**自己的**）────────────────────────────────────────

    /**
     * 自己的偏好行。
     *
     * <p>⚠️ <strong>不在列表里的组合 = 默认开启</strong>（不是关闭）——
     * 界面必须能说清这一点（{@code 04} §3.5 要求 {@code GET} 回显「默认值来自哪里」）。
     *
     * @return 偏好行（可能为空）
     * @throws NexoraException 未登录（401）
     */
    @Transactional(readOnly = true)
    public List<NotificationPreference> myPreferences() {
        return preferenceRepository.listByUser(guard.tenantId(), guard.requireUserId());
    }
}
