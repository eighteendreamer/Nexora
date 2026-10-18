package com.nexora.deployment.adapter.input.web.dto;

/**
 * 拒绝发布请求体（{@code 04} §2.3 端点 14）。
 *
 * @param reason 理由（**必填** —— 它是审计的关键）
 */
public record RejectReleaseRequest(String reason) {
}
