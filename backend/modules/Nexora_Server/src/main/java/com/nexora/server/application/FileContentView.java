package com.nexora.server.application;

/**
 * 一次文件预览的结果（{@code 04-api-contract.md} §1.4 端点 30）。
 *
 * <h2>⚠️ {@code binary} 让前端<u>不要</u>把二进制当文本渲染</h2>
 * <p>若把一个 ELF / 图片的字节按 UTF-8 解码塞进 {@code content}，
 * 前端会渲染出一屏乱码，而用户以为「文件坏了」。
 * <p>判定用「含 {@code NUL} 字节」这个经典启发式 ——
 * 文本文件（含 UTF-8 中文）不会有 {@code NUL}。
 *
 * @param path      文件路径
 * @param sizeBytes 实际读到的字节数
 * @param content   文本内容（{@code binary = true} 时为空串）
 * @param binary    是否判定为二进制
 * @param truncated 是否因超过预览上限被截断
 */
public record FileContentView(
        String path,
        long sizeBytes,
        String content,
        boolean binary,
        boolean truncated) {
}
