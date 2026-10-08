package com.nexora.storage.application.command;

import com.nexora.storage.domain.model.ContentType;
import com.nexora.storage.domain.model.ObjectSize;
import java.util.Objects;

/**
 * 预分配（签发上传地址）命令（{@code 04-api-contract.md} §3.1）。
 *
 * @param declaredSize 客户端申报的大小（**必填** —— 它决定走单次还是分片）
 * @param contentType  MIME 类型，可为 {@code null}
 */
public record PresignUploadCommand(ObjectSize declaredSize, ContentType contentType) {

    /**
     * 紧凑构造器：只做非空断言。
     *
     * <p>⚠️ {@code declaredSize} <strong>必填</strong> ——
     * 缺它就无法决定走单次还是分片，而「默认走单次」会让 >8 MiB 的上传
     * 在传输层静默失败（{@code 01-module-design} D6）。
     *
     * @param declaredSize 申报大小
     * @param contentType  MIME 类型，可为 {@code null}
     */
    public PresignUploadCommand {
        Objects.requireNonNull(declaredSize, "申报大小不可为空（它决定单次还是分片）");
    }
}
