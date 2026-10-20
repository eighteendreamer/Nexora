package com.nexora.artifact.adapter.input.web.dto;

import com.nexora.artifact.application.DownloadView;

/**
 * 下载跳转响应（{@code 04} §3.4）。
 *
 * <p>⚠️ {@code downloadUrl} <b>恒为 null</b>（见 {@link DownloadView} 的类注释）：
 * 文件类制品要给 M19 的 {@code storageKey}，OCI 制品要给 {@code pullReference}。
 *
 * @param kind          类型
 * @param storageKey    存储键（`OCI` 为 {@code null}）
 * @param downloadUrl   跳转地址（恒 {@code null}）
 * @param pullReference `docker pull` 地址（`FILE` 为 {@code null}）
 * @param hint          下一步说明
 */
public record DownloadResponse(
        String kind, String storageKey, String downloadUrl, String pullReference, String hint) {

    /**
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static DownloadResponse from(DownloadView view) {
        return new DownloadResponse(
                view.kind(), view.storageKey(), view.downloadUrl(), view.pullReference(), view.hint());
    }
}
