package com.nexora.storage.adapter.input.web.dto;

import com.nexora.storage.domain.port.PresignedPart;
import java.time.Instant;

/**
 * 一个分片的预签名地址（{@code 04-api-contract.md} §3.2，端点 4 的响应元素）。
 *
 * <p>⚠️ <strong>这个 URL 就是凭据</strong>（有效期内可直接 PUT）——
 * 与下载地址同理，**不写进审计、不写进日志**（{@code 01-module-design} D8）。
 *
 * @param partNumber 分片序号（从 1 起）
 * @param url        预签名 URL
 * @param expiresAt  过期时刻
 */
public record PresignedPartResponse(int partNumber, String url, Instant expiresAt) {

    /**
     * 由端口类型转换。
     *
     * @param part 端口的分片类型
     * @return 响应元素
     */
    public static PresignedPartResponse from(PresignedPart part) {
        return new PresignedPartResponse(part.partNumber(), part.url(), part.expiresAt());
    }
}
