package com.nexora.notification.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.List;
import java.util.Map;

/**
 * 手动发送请求（{@code 04-api-contract} §3.2，运维/调试用）。
 *
 * <p>⚠️ <strong>不接收渲染后的正文</strong>：调用方给<strong>变量</strong>，服务端渲染 ——
 * 否则「渲染规则」会有第二份实现（{@code 04} §3.2）。
 *
 * @param recipientUserId 收件人<strong>账号</strong> id（不是邮箱/手机号）
 * @param templateCode    模板码
 * @param variables       模板变量
 * @param channels        渠道；⚠️ <strong>省略或为空 = 按工作流配置</strong>
 */
public record SendNotificationRequest(
        @NotNull(message = "收件人不能为空") @Positive(message = "收件人必须为正数") Long recipientUserId,
        @NotBlank(message = "模板码不能为空") String templateCode,
        Map<String, String> variables,
        List<String> channels) {
}
