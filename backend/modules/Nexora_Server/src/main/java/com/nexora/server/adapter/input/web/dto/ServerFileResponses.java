package com.nexora.server.adapter.input.web.dto;

import com.nexora.server.application.FileContentView;
import com.nexora.server.application.FileEntryView;
import java.time.Instant;

/**
 * 文件管理响应（{@code 04-api-contract.md} §1.4 端点 29–31）。
 *
 * <h2>⚠️ 三个响应合成一个文件，因为它们描述同一件事的三个面</h2>
 * <p>列目录 / 读内容 / 上传结果 —— 它们是<strong>同一组端点</strong>的响应，
 * 且都很小。分成三个文件会让「文件管理返回什么」散在三处，
 * 而它们的字段之间有关联（{@code path} 与 {@code sizeBytes} 在两个里都有）。
 */
public final class ServerFileResponses {

    /**
     * 工具类，不实例化。
     */
    private ServerFileResponses() {
    }

    /**
     * 一个目录条目。
     *
     * @param name        名称
     * @param directory   是否目录
     * @param sizeBytes   字节数
     * @param modifiedAt  修改时间
     * @param permissions 权限串
     */
    public record FileEntry(
            String name,
            boolean directory,
            long sizeBytes,
            Instant modifiedAt,
            String permissions) {

        /**
         * 从读模型转换。
         *
         * @param view 读模型
         * @return 响应
         */
        public static FileEntry from(FileEntryView view) {
            return new FileEntry(
                    view.name(), view.directory(), view.sizeBytes(),
                    view.modifiedAt(), view.permissions());
        }
    }

    /**
     * 文件内容预览。
     *
     * @param path      文件路径
     * @param sizeBytes 实际读到的字节数
     * @param content   文本内容（{@code binary = true} 时为空串）
     * @param binary    是否二进制
     * @param truncated 是否被截断
     */
    public record FileContent(
            String path,
            long sizeBytes,
            String content,
            boolean binary,
            boolean truncated) {

        /**
         * 从读模型转换。
         *
         * @param view 读模型
         * @return 响应
         */
        public static FileContent from(FileContentView view) {
            return new FileContent(
                    view.path(), view.sizeBytes(), view.content(), view.binary(), view.truncated());
        }
    }

    /**
     * 上传结果。
     *
     * <p>⚠️ <strong>不返回文件内容</strong> —— 它是用户自己传上去的。
     *
     * @param path      目标路径
     * @param sizeBytes 写入字节数
     */
    public record UploadResult(String path, long sizeBytes) {
    }
}
