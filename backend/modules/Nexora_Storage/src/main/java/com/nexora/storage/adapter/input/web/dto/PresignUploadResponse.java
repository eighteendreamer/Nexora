package com.nexora.storage.adapter.input.web.dto;

import com.nexora.storage.application.query.PresignResult;
import com.nexora.storage.domain.port.PresignedPart;
import com.nexora.storage.domain.port.PresignedUpload;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 预分配响应（{@code 04-api-contract.md} §3.1）。
 *
 * <h2>⚠️ 为什么<u>同时</u>返回 {@code id} 与 {@code key}</h2>
 * <p><strong>{@code id} 给本模块的后续端点用</strong>，<strong>{@code key} 给消费方存</strong>
 * （M07/M08/M09 的 {@code *_attachment.storage_key}）。
 * <p>⚠️ 两个都不能少：{@code key} 里含 3 个 {@code /}，<strong>不能做路径变量</strong>
 * （{@code 04-api-contract} §一）。
 *
 * @param id        对象标识
 * @param key       对象键
 * @param status    状态（**恒为 {@code PENDING}**）
 * @param multipart 是否分片
 * @param upload    单次上传信息；分片时为 {@code null}
 * @param uploadId  分片会话 id；非分片时为 {@code null}
 * @param partSize  分片大小；非分片时为 {@code null}
 * @param parts     分片地址；非分片时为空
 * @param expiresAt 过期时刻
 */
public record PresignUploadResponse(
        long id,
        String key,
        String status,
        boolean multipart,
        UploadInfo upload,
        String uploadId,
        Long partSize,
        List<PartInfo> parts,
        Instant expiresAt) {

    /**
     * 单次上传信息。
     *
     * @param url    预签名 URL
     * @param method HTTP 方法
     * @param headers ⚠️ **必须原样带上的头**（它们是签名的一部分）
     */
    public record UploadInfo(String url, String method, Map<String, String> headers) {
    }

    /**
     * 分片地址。
     *
     * @param partNumber 分片序号（从 1 开始）
     * @param url        预签名 URL
     * @param expiresAt  过期时刻
     */
    public record PartInfo(int partNumber, String url, Instant expiresAt) {
    }

    /**
     * 由应用层结果构造。
     *
     * @param result 预分配结果
     * @return 响应
     */
    public static PresignUploadResponse from(PresignResult result) {
        PresignedUpload upload = result.upload();
        return new PresignUploadResponse(
                result.id(),
                result.key(),
                result.status(),
                upload.multipart(),
                upload.multipart()
                        ? null
                        : new UploadInfo(upload.url(), upload.method(), upload.headers()),
                upload.multipart() ? upload.uploadId() : null,
                upload.partSize(),
                upload.parts().stream().map(PresignUploadResponse::toPart).toList(),
                result.expiresAt());
    }

    private static PartInfo toPart(PresignedPart part) {
        return new PartInfo(part.partNumber(), part.url(), part.expiresAt());
    }
}
