package com.nexora.storage.domain.port;

import com.nexora.storage.domain.model.ObjectEtag;
import com.nexora.storage.domain.model.ObjectSize;
import java.util.Objects;

/**
 * 一个<strong>已上传</strong>分片的事实（{@code listParts()} 的返回）。
 *
 * <p>用途：断点续传 —— 客户端先查哪些分片已经传成功，<strong>只重传缺的那几个</strong>
 * （{@code 04-api-contract.md} 端点 5）。
 *
 * @param partNumber 分片序号（从 1 开始）
 * @param size       分片大小
 * @param etag       分片的 ETag
 */
public record UploadedPart(int partNumber, ObjectSize size, ObjectEtag etag) {

    /**
     * 紧凑构造器：只做非空与范围断言。
     *
     * @param partNumber 分片序号
     * @param size       分片大小
     * @param etag       分片 ETag
     */
    public UploadedPart {
        if (partNumber < 1) {
            throw new IllegalArgumentException("分片序号必须从 1 开始，实际：" + partNumber);
        }
        Objects.requireNonNull(size, "分片大小不可为空");
        Objects.requireNonNull(etag, "分片 ETag 不可为空");
    }
}
