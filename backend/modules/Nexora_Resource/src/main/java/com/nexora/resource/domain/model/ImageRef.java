package com.nexora.resource.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.resource.domain.ResourceErrorCode;

/**
 * Docker 镜像引用（{@code <repository>:<tag>} 或 {@code <repository>@<digest>}）。
 *
 * <h2>⚠️ 它是「引用」而不是「标识」</h2>
 * <p>同一个引用可以被**重新指向**别的镜像（`docker tag` / 重新拉取）。
 * <p>而 {@link ImageId} 是**内容寻址**的，不可变。
 * <p>⚠️ 因此<strong>资源表同时存两者</strong>：
 * <ul>
 *   <li>{@code image_ref} 给**人看**（「我这个容器跑的是哪个镜像」）；</li>
 *   <li>{@code image_id} 给**差异判定**用（引用没变但内容变了 = 镜像被重新拉取了）。</li>
 * </ul>
 *
 * <h2>⚠️ 为什么它<u>不</u>做白名单</h2>
 * <p>它<strong>不进命令</strong>（只用于展示与匹配），因此按
 * {@code 02-domain-model} §2.1 的判据（「会不会进命令」决定校验强度）——
 * 只校验非空与长度。
 * <p>⚠️ 若对它也用白名单，{@code registry.example.com:5000/app:v1} 里的 {@code :}
 * 与 {@code /} 会被**误拒** —— 而那是**最常见的写法之一**。
 *
 * @param value 镜像引用
 */
public record ImageRef(String value) {

    /** 最长 512 字符。 */
    private static final int MAX_LENGTH = 512;

    /**
     * 构造并校验。
     *
     * @param value 镜像引用
     * @throws NexoraException 为空 / 过长
     */
    public ImageRef {
        if (value == null || value.isBlank()) {
            throw new NexoraException(ResourceErrorCode.RESOURCE_UNSAFE_NAME, "镜像引用不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_UNSAFE_NAME,
                    "镜像引用不能超过 " + MAX_LENGTH + " 个字符");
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
