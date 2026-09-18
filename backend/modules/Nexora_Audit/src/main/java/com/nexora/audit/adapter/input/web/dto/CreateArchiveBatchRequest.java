package com.nexora.audit.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 创建归档批次的请求。
 *
 * <p>对应 {@code 04-api-contract.md} §8。
 *
 * @param partitionName 分区名，格式 {@code audit_log_YYYY_MM}
 * @param targetUri     归档目标。**由调用方给出而不是服务端拼**：
 *                      归档目标是部署环境相关的，写死在代码里会让
 *                      「测试环境归档到生产目录」这种事变成可能
 * @param confirmed     是否已二次确认
 */
public record CreateArchiveBatchRequest(
        @NotBlank String partitionName,
        @NotBlank String targetUri,
        @NotNull Boolean confirmed) {
}
