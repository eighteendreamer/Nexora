package com.nexora.notification.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.notification.api.EventSendResult;
import com.nexora.notification.api.NotificationFacade;
import com.nexora.notification.api.NotificationRequest;
import com.nexora.notification.application.NotificationDispatchService;
import com.nexora.notification.domain.model.EventCode;
import com.nexora.notification.domain.model.Notification;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationWorkflow;
import com.nexora.notification.domain.repository.NotificationWorkflowRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 通知门面的实现（{@code 01-module-design} §一：实现在 {@code infrastructure}）。
 *
 * <h2>⚠️ 它<u>只</u>做两件事：解析操作人 + 委托</h2>
 * <p>业务编排全在 {@link NotificationDispatchService} ——
 * 让门面也写一份编排会让「一次通知怎么做」有<strong>第二份实现</strong>
 * （{@code MEMORY.md} 1.12）。
 *
 * <h2>⚠️ 为什么门面能解析操作人</h2>
 * <p>调用方（M12/M13/M14）在自己的请求上下文里调本方法，
 * 因此 {@link CurrentOperatorResolver} 能读到<strong>当前登录用户</strong>。
 * ⚠️ 未登录时它返回 {@code anonymous} —— 那是<strong>合法</strong>的
 * （定时任务、系统触发都可能没有「人」）。
 *
 * <h2>⚠️ 租户由调用方显式传</h2>
 * <p>与 M19 的 {@code StorageFacade.requireIssued(key, tenantId)} 同一条理由：
 * 显式传让调用方<strong>无法误用「我的租户」</strong> ——
 * 而跨租户发通知是<strong>不会报错</strong>的越权。
 */
@Component
public class NotificationFacadeImpl implements NotificationFacade {

    private static final Logger LOG = LoggerFactory.getLogger(NotificationFacadeImpl.class);

    private final NotificationDispatchService dispatchService;
    private final NotificationWorkflowRepository workflowRepository;
    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造。
     *
     * @param dispatchService    编排服务
     * @param workflowRepository 工作流仓储（{@code sendByEvent} 要靠它解析收件人）
     * @param operatorResolver   操作人解析器（Core）
     */
    public NotificationFacadeImpl(
            NotificationDispatchService dispatchService,
            NotificationWorkflowRepository workflowRepository,
            CurrentOperatorResolver operatorResolver) {
        this.dispatchService = dispatchService;
        this.workflowRepository = workflowRepository;
        this.operatorResolver = operatorResolver;
    }

    @Override
    public long send(long tenantId, NotificationRequest request) {
        String operator = operatorResolver.resolve();
        Notification notification = dispatchService.send(tenantId, operator, request);
        return notification.id();
    }

    @Override
    public EventSendResult sendByEvent(
            long tenantId, String eventCode, Map<String, String> variables) {
        return sendByEvent(tenantId, eventCode, variables, null);
    }

    @Override
    public EventSendResult sendByEvent(
            long tenantId,
            String eventCode,
            Map<String, String> variables,
            List<String> channelsOverride) {
        // ── ① 工作流（三种「根本没试」的结果在这一段全部返回）────────────
        NotificationWorkflow workflow = workflowRepository
                .findByEventCode(tenantId, new EventCode(eventCode))
                .orElse(null);
        if (workflow == null) {
            return EventSendResult.noWorkflow();
        }
        if (!workflow.enabled()) {
            // ⚠️ 「有意停用」不是错误 —— 调用方**不该**把它当故障告警。
            return EventSendResult.disabled();
        }
        if (workflow.recipientUserIds().isEmpty()) {
            // ⚠️⚠️ **配置错误**：启用着但没配收件人 = 通知静默地没人收到。
            //    **不静默跳过**，也不当成「成功发了 0 条」。
            LOG.warn("M20 按事件码发送：工作流启用着但没有收件人（eventCode={}）", eventCode);
            return EventSendResult.recipientsMissing();
        }

        // ── ② 扇出（⚠️ 一个收件人失败**不中止**其余）────────────────────
        String operator = operatorResolver.resolve();
        List<String> channels = (channelsOverride != null && !channelsOverride.isEmpty())
                ? List.copyOf(channelsOverride)
                : workflow.channels().stream().map(NotificationChannel::name).toList();
        List<Long> notificationIds = new ArrayList<>(workflow.recipientUserIds().size());
        int failed = 0;
        for (Long recipientUserId : workflow.recipientUserIds()) {
            try {
                Notification notification = dispatchService.send(
                        tenantId,
                        operator,
                        new NotificationRequest(
                                recipientUserId,
                                workflow.templateCode().value(),
                                variables,
                                channels));
                notificationIds.add(notification.id());
            } catch (NexoraException ex) {
                failed++;
                // ⚠️ 只记收件人 id 与事件码 —— **不记模板正文**（02 §2.2）。
                LOG.warn(
                        "M20 按事件码发送：收件人 {} 失败（eventCode={}）：{}",
                        recipientUserId,
                        eventCode,
                        ex.getMessage());
            }
        }
        EventSendResult.Status status;
        if (failed == 0) {
            status = EventSendResult.Status.SENT;
        } else if (notificationIds.isEmpty()) {
            // ⚠️ 「试了，全挂了」与「根本没试」是两件事。
            status = EventSendResult.Status.FAILED;
        } else {
            status = EventSendResult.Status.PARTIALLY_SENT;
        }
        return new EventSendResult(
                status, workflow.recipientUserIds().size(), notificationIds.size(), failed,
                List.copyOf(notificationIds));
    }
}
