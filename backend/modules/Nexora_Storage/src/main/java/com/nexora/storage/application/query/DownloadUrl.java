package com.nexora.storage.application.query;

import java.time.Instant;

/**
 * 下载地址（{@code 04-api-contract.md} §3.5）。
 *
 * <h2>⚠️ {@code fileName} 只是「建议」</h2>
 * <p>真正的响应头 {@code Content-Disposition: attachment; filename*=UTF-8''…}
 * 由<strong>签名时</strong>写死（{@code 01-module-design} D7），客户端<strong>改不了</strong>。
 * <p>⚠️ 这是<strong>刻意的</strong>：不带 {@code attachment} 时浏览器会<strong>内联渲染</strong>
 * （HTML / SVG 会执行脚本）→ <strong>存储型 XSS</strong>，且<strong>全程不报错</strong>。
 *
 * @param url       预签名 URL
 * @param expiresAt 过期时刻
 * @param fileName  建议文件名
 */
public record DownloadUrl(String url, Instant expiresAt, String fileName) {
}
