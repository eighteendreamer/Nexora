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
        /**
         * 收件人账号 id（{@code null} = **不改**；空列表 = 清空）。
         *
         * <p>⚠️⚠️ 这个字段曾经**根本不存在**（2026-10-22 告警流水线实测）：
         * 工作流能在 API 里建出来，但没有任何办法配置收件人 ——
         * 而 {@code sendByEvent} 对「启用但没配收件人」是**明确拒绝**的
         * （`recipientsMissing`，不静默跳过）。结果就是
         * <strong>M12 告警 / M14 CI 失败 / M15 发布失败的通知全部发不出去</strong>，
         * 而且不报错 —— 只有看日志里的 WARN 才会发现。
         *
         * <p>⚠️ 重复的 id 会被去重（重复会让同一个人收到两条）。
         */
        List<Long> recipientUserIds,
        Long version) {
}
