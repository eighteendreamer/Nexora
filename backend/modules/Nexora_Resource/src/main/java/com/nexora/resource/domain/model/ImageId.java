package com.nexora.resource.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.resource.domain.ResourceErrorCode;

/**
 * Docker 镜像标识（<strong>{@code sha256:} + 64 位小写十六进制</strong>）。
 *
 * <h2>⚠️⚠️ 它必须带 {@code sha256:} 前缀 —— 与 {@link ImageRef} 是两回事</h2>
 * <p><strong>实测</strong>（本机 Docker 29.3.1）：
 * <pre>
 * docker images --no-trunc --format '{{json .}}'
 *   → {"ID":"sha256:ac461fb352abc50da10a51c7d02462e9c05488f11f53f14b3ad79a8145f638a0", ...}
 *
 * docker ps --no-trunc --format '...{{.Image}}...'
 *   → eighteenyear/bigdata-pytorch:2.6.1        ← 这是**引用**，不是 id
 * </pre>
 *
 * <p>两者<strong>不能混用</strong>：一个是内容寻址的<strong>不可变</strong>标识，
 * 另一个是<strong>可被重新指向</strong>的标签。
 * <p>把 {@code ImageRef} 当 {@code ImageId} 用，会让「同一个镜像换了 tag」变成
 * 「两个不同的镜像」—— 而它<strong>不报错</strong>。
 *
 * <p>库层同源：{@code ck_resource_image_id_format}。
 *
 * @param value {@code sha256:} + 64 位小写十六进制
 */
public record ImageId(String value) {

    /** 前缀。 */
    private static final String PREFIX = "sha256:";

    /**
     * 构造并校验。
     *
     * @param value 镜像 id
     * @throws NexoraException 为空 / 缺前缀 / 长度不对 / 含非十六进制字符
     */
    public ImageId {
        if (value == null || value.isBlank()) {
            throw new NexoraException(ResourceErrorCode.RESOURCE_UNSAFE_NAME, "镜像 id 不能为空");
        }
        String trimmed = value.trim().toLowerCase(java.util.Locale.ROOT);
        if (!trimmed.startsWith(PREFIX)) {
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_UNSAFE_NAME,
                    "镜像 id 必须以 " + PREFIX + " 开头（docker images 给的就是带前缀的）");
        }
        String hex = trimmed.substring(PREFIX.length());
        if (hex.length() != 64 || !hex.matches("[0-9a-f]{64}")) {
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_UNSAFE_NAME, "镜像 id 的 sha256 部分必须是 64 位十六进制");
        }
        value = trimmed;
    }

    /**
     * 序列化为<strong>纯字符串</strong>（而不是 {@code {"value": "..."}}）。
     *
     * <h2>⚠️⚠️ 为什么需要它</h2>
     * <p>Java 的 record 默认序列化成对象 —— {@code ContainerId} 会变成
     * {@code {"containerId": {"value": "e098…"}}}，而前端期望的是
     * {@code {"containerId": "e098…"}}。
     *
     * <p>⚠️ 这与 M10 不同：M10 的响应是<strong>专门的 DTO</strong>
     * （值对象从不直接上线），而本模块直接返回领域读模型 ——
     * 因此值对象的序列化形状**就是**接口形状。
     *
     * <p><strong>判据：一个「单值」的类型，它在 JSON 里就该是一个值，而不是一个对象。</strong>
     *
     * @return 值
     */
    @com.fasterxml.jackson.annotation.JsonValue
    public String jsonValue() {
        return value;
    }

    @Override
    public String toString() {
        return value;
    }
}
