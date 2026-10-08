package com.nexora.storage.application.query;

import com.nexora.storage.domain.port.PresignedUpload;
import java.time.Instant;

/**
 * 预分配的结果（{@code 04-api-contract.md} §3.1）。
 *
 * <h2>⚠️ 为什么<u>同时</u>给 {@code id} 与 {@code key}</h2>
 * <p><strong>{@code id} 给本模块的后续端点用</strong>（核实 / 下载 / 删除 / 分片续签），
 * <strong>{@code key} 给消费方存</strong>（M07/M08/M09 的 {@code *_attachment.storage_key}）。
 * <p>⚠️ 两个都不能少：{@code key} 里含 3 个 {@code /}，<strong>不能做路径变量</strong>
 * （{@code 04-api-contract} §一），因此后续端点只能用 {@code id}。
 *
 * @param id      对象标识（数据库生成）
 * @param key     对象键（消费方要存的那个）
 * @param status  状态（**恒为 {@code PENDING}** —— 此刻存储里还没有字节）
 * @param upload  上传地址
 * @param expiresAt 上传地址的过期时刻
 */
public record PresignResult(
        long id,
        String key,
        String status,
        PresignedUpload upload,
        Instant expiresAt) {
}
