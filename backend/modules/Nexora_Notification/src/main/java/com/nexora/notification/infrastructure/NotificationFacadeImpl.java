package com.nexora.notification.infrastructure;

import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.notification.api.NotificationFacade;
import com.nexora.notification.api.NotificationRequest;
import com.nexora.notification.application.NotificationDispatchService;
import com.nexora.notification.domain.model.Notification;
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

    private final NotificationDispatchService dispatchService;
    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造。
     *
     * @param dispatchService  编排服务
     * @param operatorResolver 操作人解析器（Core）
     */
    public NotificationFacadeImpl(
            NotificationDispatchService dispatchService, CurrentOperatorResolver operatorResolver) {
        this.dispatchService = dispatchService;
        this.operatorResolver = operatorResolver;
    }

    @Override
    public long send(long tenantId, NotificationRequest request) {
        String operator = operatorResolver.resolve();
        Notification notification = dispatchService.send(tenantId, operator, request);
        return notification.id();
    }
}
