package com.nexora.cicd.adapter.input.web.dto;

/**
 * 轮换 webhook token 的响应（{@code 04} §2.1 端点 5 —— **新明文只出现这一次**）。
 *
 * @param webhookToken **新明文 token**（只回显一次）
 * @param webhookUrl   webhook 相对路径（前端拼 origin）
 */
public record WebhookTokenResponse(String webhookToken, String webhookUrl) {
}
