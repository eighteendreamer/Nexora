package com.nexora.storage.domain.port;

import java.time.Instant;
import java.util.Objects;

/**
 * 一个分片的预签名上传地址（{@code 04-api-contract.md} §3.1）。
 *
 * @param partNumber 分片序号（<strong>从 1 开始</strong>，S3 的规定）
 * @param url        预签名 URL
 * @param expiresAt  过期时刻
 */
public record PresignedPart(int partNumber, String url, Instant expiresAt) {

    /**
     * 紧凑构造器：只做非空与范围断言。
     *
     * @param partNumber 分片序号
     * @param url        预签名 URL
     * @param expiresAt  过期时刻
     */
    public PresignedPart {
        if (partNumber < 1) {
            // ⚠️ S3 的分片序号从 1 开始；从 0 开始会在 Complete 时报 InvalidPart
            throw new IllegalArgumentException("分片序号必须从 1 开始，实际：" + partNumber);
        }
        Objects.requireNonNull(url, "预签名 URL 不可为空");
        Objects.requireNonNull(expiresAt, "过期时刻不可为空");
    }
}
