package com.nexora.storage.adapter.input.web.dto;

import com.nexora.storage.domain.port.UploadedPart;

/**
 * 一个已上传的分片（{@code 04-api-contract.md} §3.2，端点 5 的响应元素）。
 *
 * <p>⚠️ 它来自<strong>对象存储那一侧</strong>（{@code provider.listParts}），
 * 不是本地记录 —— 客户端据此只重签缺的那些分片。
 *
 * <p>⚠️ <strong>不含 URL</strong>：已上传的分片不需要重签，因此没有地址可给。
 *
 * @param partNumber 分片序号（从 1 起）
 * @param size       该分片的字节数
 * @param etag       该分片的 ETag（含引号）—— 完成分片时**原样回传**
 */
public record UploadedPartResponse(int partNumber, long size, String etag) {

    /**
     * 由端口类型转换。
     *
     * @param part 端口的分片类型
     * @return 响应元素
     */
    public static UploadedPartResponse from(UploadedPart part) {
        return new UploadedPartResponse(part.partNumber(), part.size().bytes(), part.etag().value());
    }
}
