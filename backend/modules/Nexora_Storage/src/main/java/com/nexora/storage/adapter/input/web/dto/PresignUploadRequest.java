package com.nexora.storage.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 预分配请求（{@code 04-api-contract.md} §3.1）。
 *
 * <p>⚠️ <strong>{@code declaredSize} 必填</strong> —— 它决定走单次还是分片。
 * 缺它时「默认走单次」会让 &gt;8 MiB 的上传在传输层静默失败。
 *
 * @param declaredSize 申报大小（字节）
 * @param contentType  MIME 类型，可为 {@code null}
 */
public record PresignUploadRequest(
        @NotNull(message = "申报大小不能为空") @Positive(message = "申报大小必须为正数") Long declaredSize,
        @Size(max = 255, message = "MIME 类型不能超过 255 个字符") String contentType) {
}
