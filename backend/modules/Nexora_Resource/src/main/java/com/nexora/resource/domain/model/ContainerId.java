package com.nexora.resource.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.resource.domain.ResourceErrorCode;

/**
 * Docker 容器标识（<strong>64 位小写十六进制</strong>）。
 *
 * <h2>⚠️⚠️ 为什么构造器<u>拒绝</u> 12 位的短 id</h2>
 * <p>{@code docker ps} <strong>不加 {@code --no-trunc} 时给的是 12 位</strong>，
 * 而 12 位<strong>不保证唯一</strong>（在「一台机器上很多容器」时不是零概率）。
 *
 * <p>而本模块的<strong>自然键就是容器 id</strong>
 * （{@code 00-scope.md} D4：容器被重建时会换 id，用名字做键会把「重建」看成「没变」）。
 * 一旦键被截断，「去重」与「差异」都会<strong>静默出错</strong>。
 *
 * <p><strong>因此拒绝 12 位不是「多此一举」，而是把「忘了加 --no-trunc」
 * 从「一个静默的缺陷」变成「解析层的显式失败」。</strong>
 *
 * <p>库层同源：{@code ck_resource_container_id_format}（正则 {@code ^[0-9a-f]{64}$}）。
 *
 * @param value 64 位小写十六进制
 */
public record ContainerId(String value) {

    /** 完整 id 的长度。 */
    private static final int LENGTH = 64;

    /**
     * 构造并校验。
     *
     * @param value 容器 id
     * @throws NexoraException 为空 / 长度不是 64 / 含非十六进制字符
     */
    public ContainerId {
        if (value == null || value.isBlank()) {
            throw new NexoraException(ResourceErrorCode.RESOURCE_UNSAFE_NAME, "容器 id 不能为空");
        }
        String trimmed = value.trim().toLowerCase(java.util.Locale.ROOT);
        if (trimmed.length() != LENGTH) {
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_UNSAFE_NAME,
                    "容器 id 必须是 " + LENGTH + " 位十六进制，实际 " + trimmed.length()
                            + " 位。⚠️ 12 位是 docker 未加 --no-trunc 时的截断值，"
                            + "而截断的 id 不保证唯一。");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            boolean hex = (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f');
            if (!hex) {
                throw new NexoraException(
                        ResourceErrorCode.RESOURCE_UNSAFE_NAME, "容器 id 只能含 0-9 与 a-f");
            }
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
