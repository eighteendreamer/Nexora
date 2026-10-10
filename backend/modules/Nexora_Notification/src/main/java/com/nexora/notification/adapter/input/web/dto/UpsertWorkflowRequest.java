package com.nexora.notification.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/**
 * 新建/更新工作流请求（{@code 04-api-contract} 端点 11）。
 *
 * <p>⚠️ 事件码在<strong>路径</strong>里（工作流的身份），不在请求体里。
 *
 * @param templateCode 指向的模板码
 * @param channels     渠道名（⚠️ 至少一个、**不得重复**）
 * @param version      客户端持有的版本；{@code null} 表示**新建**
 */
public record UpsertWorkflowRequest(
        @NotBlank(message = "模板码不能为空") String templateCode,
        @NotEmpty(message = "工作流至少要有一个渠道") List<String> channels,
        /** ⚠️ 是否启用；{@code null} = **不改**（新建时忽略）。 */
        Boolean enabled,
        Long version) {
}
