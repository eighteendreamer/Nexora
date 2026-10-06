package com.nexora.resource.domain.model;

/**
 * 一个被发现出来的镜像。
 *
 * <h2>⚠️ {@code sizeText} / {@code createdText} 原样存，<u>不解析</u></h2>
 * <p><strong>实测</strong>：{@code docker images} 的 {@code Size} 是 {@code "1.92GB"}
 * （人读串），且 Docker 有 {@code Size} / {@code SharedSize} / {@code UniqueSize}
 * <strong>三列</strong> —— 语义本身有歧义（「虚拟大小」还是「实际大小」）。
 * <p><strong>不解析就不会错。</strong>
 * <p>⚠️ {@code createdText}（{@code 2 weeks ago}）是<strong>相对时间</strong>，
 * <strong>绝不进差异判定</strong>。
 *
 * @param imageId     镜像 id（{@code sha256:} + 64 位）
 * @param repository  仓库
 * @param tag         标签（无标签时为 {@code <none>}）
 * @param sizeText    人读大小（可为 {@code null}）—— **只展示**
 * @param createdText 人读创建时间（可为 {@code null}）—— **只展示**
 */
public record DiscoveredImage(
        ImageId imageId, String repository, String tag, String sizeText, String createdText) {
}
