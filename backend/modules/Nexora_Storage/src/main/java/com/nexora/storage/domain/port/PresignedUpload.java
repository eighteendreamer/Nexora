package com.nexora.storage.domain.port;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 一次上传的<strong>入场券</strong>（{@code 04-api-contract.md} §3.1）。
 *
 * <p>⚠️ <strong>字节不经过本模块</strong> —— 客户端拿 {@code url} <strong>直传</strong>
 * 对象存储（{@code 00-scope} D5/D6）。
 *
 * <h2>⚠️ 分片时 {@code parts} <u>一次给全</u></h2>
 * <p>100 MB / 8 MiB ≈ 13 个分片 —— 一次给完<strong>省 13 次往返</strong>；
 * 而预签名 URL 有 TTL，<strong>一次给完不会让它们提前过期</strong>。
 *
 * @param url        单次上传的预签名 URL；<strong>分片时为 {@code null}</strong>
 * @param method     HTTP 方法（{@code PUT}）
 * @param headers    ⚠️ <strong>客户端必须原样带上的头</strong>（含 {@code Content-Type}）——
 *                   它们是<strong>签名的一部分</strong>，漏带会得到 {@code SignatureDoesNotMatch}
 * @param multipart  是否分片
 * @param uploadId   分片会话 id；<strong>非分片时为 {@code null}</strong>
 * @param partSize   分片大小；非分片时为 {@code null}
 * @param parts      分片的预签名地址；非分片时为空列表
 * @param expiresAt  过期时刻
 */
public record PresignedUpload(
        String url,
        String method,
        Map<String, String> headers,
        boolean multipart,
        String uploadId,
        Long partSize,
        List<PresignedPart> parts,
        Instant expiresAt) {

    /**
     * 紧凑构造器：只做非空与一致性断言。
     *
     * @param url       单次上传 URL
     * @param method    HTTP 方法
     * @param headers   必须原样带上的头
     * @param multipart 是否分片
     * @param uploadId  分片会话 id
     * @param partSize  分片大小
     * @param parts     分片地址
     * @param expiresAt 过期时刻
     */
    public PresignedUpload {
        Objects.requireNonNull(method, "HTTP 方法不可为空");
        Objects.requireNonNull(expiresAt, "过期时刻不可为空");
        headers = headers == null ? Map.of() : Map.copyOf(headers);
        parts = parts == null ? List.of() : List.copyOf(parts);

        if (multipart) {
            // ⚠️ 分片必须三者齐备，否则客户端无从下手
            if (uploadId == null || partSize == null || parts.isEmpty()) {
                throw new IllegalArgumentException("分片上传必须同时给出 uploadId / partSize / parts");
            }
            if (url != null) {
                throw new IllegalArgumentException("分片上传不应同时给出单次上传 URL");
            }
        } else {
            if (url == null) {
                throw new IllegalArgumentException("非分片上传必须给出 URL");
            }
            if (uploadId != null || partSize != null || !parts.isEmpty()) {
                throw new IllegalArgumentException("非分片上传不应携带分片信息");
            }
        }
    }
}
