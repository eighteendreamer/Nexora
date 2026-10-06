package com.nexora.resource.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.resource.domain.ResourceErrorCode;

/**
 * Nginx 的 {@code server_name}（<strong>刻意不做白名单</strong>）。
 *
 * <h2>⚠️⚠️ 它为什么与 {@link ContainerName} 的校验强度<u>不对称</u></h2>
 * <table border="1">
 *   <caption>判据：会不会进命令</caption>
 *   <tr><th>值对象</th><th>会进命令吗</th><th>校验</th></tr>
 *   <tr><td>{@link ContainerName} / {@link VolumeName} / …</td><td>✅ 会（{@code docker stop <name>}）</td>
 *       <td><strong>白名单</strong>（严）</td></tr>
 *   <tr><td><strong>本类</strong></td><td>❌ 不会（只用于展示与匹配）</td>
 *       <td><strong>长度 + 非空</strong>（宽）</td></tr>
 * </table>
 *
 * <p><strong>判据：「这个值会不会进命令」决定校验的强度。</strong>
 *
 * <h2>⚠️ 若对它也用白名单，会误拒最常见的写法</h2>
 * <p>{@code server_name} 的语法<strong>比容器名宽得多</strong>：
 * <ul>
 *   <li>{@code *.example.com} —— 通配符（**最常见**）；</li>
 *   <li>{@code ~^www\d+\.} —— 正则（Nginx 支持）；</li>
 *   <li>{@code _} —— catch-all 的惯用写法；</li>
 *   <li>{@code ""} —— 空字符串（匹配无 Host 头的请求）。</li>
 * </ul>
 * <p>用容器名的白名单会把前两个<strong>误拒</strong> —— 而那意味着
 * <strong>用户看不见自己最常用的站点</strong>。
 *
 * @param value server_name 的取值
 */
public record NginxServerName(String value) {

    /** 最长 512 字符（Nginx 本身对 server_name 没有硬限制，这里取一个防滥用的上界）。 */
    private static final int MAX_LENGTH = 512;

    /**
     * 构造并校验。
     *
     * @param value server_name
     * @throws NexoraException 为空 / 过长
     */
    public NginxServerName {
        if (value == null || value.isBlank()) {
            // ⚠️ 注意：Nginx 允许 `server_name "";`（空字符串），
            //    但它在 `nginx -T` 的输出里是一个显式的 `""`，
            //    解析层会把它归一成 `_`（catch-all）——因此这里拒绝空白是安全的
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_UNSAFE_NAME, "server_name 不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_UNSAFE_NAME,
                    "server_name 不能超过 " + MAX_LENGTH + " 个字符");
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
