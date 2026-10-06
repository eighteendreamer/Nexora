package com.nexora.server.application;

import java.time.Instant;

/**
 * 一个目录条目（{@code 04-api-contract.md} §1.4 端点 29）。
 *
 * @param name        名称
 * @param directory   是否目录
 * @param sizeBytes   字节数（目录为 {@code 0}）
 * @param modifiedAt  修改时间
 * @param permissions 权限串（如 {@code -rw-r--r--}）
 */
public record FileEntryView(
        String name,
        boolean directory,
        long sizeBytes,
        Instant modifiedAt,
        String permissions) {
}
