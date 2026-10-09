package com.nexora.notification.application.command;

import com.nexora.notification.domain.model.EventCode;
import com.nexora.notification.domain.model.TemplateCode;
import java.util.List;

/**
 * 新建/更新工作流的命令（{@code 04-api-contract} 端点 11）。
 *
 * <p>⚠️ 身份是<strong>事件码</strong>（{@code uk_notification_workflow_event}）——
 * 因此端点是 {@code PUT}（upsert）而不是 {@code POST} + id：
 * 用 id 会让「同一个事件建两条」在 API 上<strong>看起来合法</strong>。
 *
 * @param eventCode    事件码（身份）
 * @param templateCode 指向的模板码
 * @param channels     渠道名（⚠️ 可为空？不 —— 工作流至少要一个渠道）
 * @param version      客户端持有的版本；{@code null} 表示**新建**
 */
public record UpsertWorkflowCommand(
        EventCode eventCode, TemplateCode templateCode, List<String> channels, Long version) {
}
