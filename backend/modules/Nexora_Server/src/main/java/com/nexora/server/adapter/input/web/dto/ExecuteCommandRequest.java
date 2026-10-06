package com.nexora.server.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 执行命令的请求体（{@code POST /api/v1/servers/{serverId}/commands}）。
 *
 * <h2>⚠️ {@code command} 的上限是 4096，与 {@code CommandText} 一致</h2>
 * <p>它在两个地方表达（这里与值对象），是<strong>刻意的</strong>：
 * 这里的 {@code @Size} 让请求<strong>在读 body 时</strong>就被拒（省掉一次反序列化），
 * 值对象的那一份保证<strong>任何其它调用路径</strong>也过不去。
 * <p>⚠️ 两处<strong>必须一致</strong> —— 不一致会让「HTTP 通过了但服务层报 400」，
 * 而那是排查成本最高的一类不一致（两层的错误码相同，位置不同）。
 *
 * @param command        命令文本
 * @param timeoutSeconds 超时秒数，可为 {@code null}（默认 30s，**硬上限 600s**）
 * @param maxOutputBytes 输出上限字节，可为 {@code null}（默认 256 KiB，**硬上限 4 MiB**）
 * @param confirmed      二次确认标记，可为 {@code null}（命中 {@code CONFIRM} 规则时必需）
 */
public record ExecuteCommandRequest(
        @NotBlank(message = "命令不能为空")
        @Size(max = 4096, message = "命令不能超过 4096 个字符")
        String command,

        Integer timeoutSeconds,
        Integer maxOutputBytes,
        Boolean confirmed) {
}
