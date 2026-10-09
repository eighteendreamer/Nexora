package com.nexora.storage.adapter.input.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 完成分片上传的请求（{@code 04-api-contract.md} §3.3，端点 6）。
 *
 * <p>⚠️⚠️ <strong>{@code etag} 必须由客户端收集</strong>：对象存储在上传
 * <strong>每个分片</strong>的响应头里返回它，服务端拿不到 ——
 * 缺一个就会得到 {@code InvalidPart}（合并失败）。
 *
 * <p>⚠️ <strong>大小也要带上</strong>：AWS SDK 的 {@code CompletedPart} 只认
 * 序号与 ETag，但本模块的端口类型 {@code UploadedPart} 带大小 ——
 * 它用于审计与「合并后的大小对不对」的核对。
 *
 * @param parts 各分片
 */
public record CompleteMultipartRequest(@NotEmpty(message = "至少要有一个分片") List<@Valid Part> parts) {

    /**
     * 一个已完成的分片。
     *
     * @param partNumber 分片序号（从 1 起）
     * @param etag       该分片的 ETag（**含引号**，原样回传）
     * @param size       该分片的字节数
     */
    public record Part(
            @Positive(message = "分片序号必须为正数") int partNumber,
            @NotBlank(message = "分片 ETag 不能为空")
                    @Size(max = 128, message = "分片 ETag 过长")
                    String etag,
            @Positive(message = "分片大小必须为正数") long size) {
    }
}
