package com.nexora.cicd.adapter.input.web.dto;

/**
 * 触发响应（{@code 04} §3.2 —— **202 即返**）。
 *
 * @param runId  新运行标识
 * @param status 状态（新建即 {@code PENDING}）
 */
public record TriggerRunResponse(long runId, String status) {
}
