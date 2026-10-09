package com.nexora.notification.adapter.input.web.dto;

import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationWorkflow;
import java.time.Instant;
import java.util.List;

/**
 * 工作流视图（{@code 04-api-contract} §2.4）。
 *
 * @param id           工作流标识
 * @param eventCode    事件码（**身份**）
 * @param templateCode 指向的模板码
 * @param channels     渠道列表
 * @param enabled      是否启用
 * @param version      乐观锁版本
 * @param createdAt    创建时刻
 * @param updatedAt    更新时刻
 */
public record NotificationWorkflowResponse(
        long id,
        String eventCode,
        String templateCode,
        List<String> channels,
        boolean enabled,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由聚合构造。
     *
     * @param workflow 工作流
     * @return 视图
     */
    public static NotificationWorkflowResponse from(NotificationWorkflow workflow) {
        return new NotificationWorkflowResponse(
                workflow.id(),
                workflow.eventCode().value(),
                workflow.templateCode().value(),
                workflow.channels().stream().map(NotificationChannel::name).toList(),
                workflow.enabled(),
                workflow.version(),
                workflow.createdAt(),
                workflow.updatedAt());
    }
}
