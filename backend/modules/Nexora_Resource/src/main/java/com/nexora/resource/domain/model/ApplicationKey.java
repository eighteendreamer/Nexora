package com.nexora.resource.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.resource.domain.ResourceErrorCode;
import java.util.Optional;

/**
 * 应用的身份（{@code 02-domain-model.md} §3.2）。
 *
 * <h2>⚠️⚠️ 为什么<u>不能</u>用「容器 id 集合」做身份</h2>
 * <p>{@code docker compose up --force-recreate} 会<strong>销毁旧容器、建一个新的</strong>
 * （<strong>新 id</strong>），而<strong>应用还是那个应用</strong>。
 *
 * <p>若身份是「容器 id 集合」，重建前后的<strong>两个 id 完全不同</strong> →
 * 平台会认为「旧应用消失了，来了个新应用」→
 * <strong>用户确认过的「应用 → 项目」关联会丢掉</strong>，而它<strong>不报错</strong>。
 *
 * <p>因此身份取<strong>稳定的名字</strong>：
 * <table border="1">
 *   <caption>两种形态</caption>
 *   <tr><th>来源</th><th>形态</th><th>例子</th></tr>
 *   <tr><td>Compose 项目</td><td>{@code compose:<项目名>}</td><td>{@code compose:dify}</td></tr>
 *   <tr><td>非 Compose 的独立容器</td><td>{@code container:<容器名>}</td><td>{@code container:redis-cache}</td></tr>
 * </table>
 *
 * <h2>⚠️ 两种形态的<u>边界</u>是「有没有 Compose 标签」</h2>
 * <p>判据是容器上的 {@code com.docker.compose.project} 标签
 * （<strong>实测</strong>：本机没有 Compose 容器，因此该标签为空串）。
 * <p>⚠️ 一个 Compose 项目下的<strong>每个容器</strong>都有这个标签 ——
 * 因此它们<strong>归到同一个应用</strong>，这正是我们要的。
 *
 * <h2>⚠️ 名字里可能有 {@code :}</h2>
 * <p>Docker 的名字<strong>不含 {@code :}</strong>（白名单里没有它），
 * 因此用<strong>第一个</strong> {@code :} 分割是安全的。
 * <p>本类用 {@code indexOf(':')} 而不是 {@code split(":")} ——
 * 后者在名字含 {@code :} 时会切出多于两段，而<strong>那不会报错</strong>，
 * 只会让「应用名」变成名字的第一段。
 *
 * @param value 形如 {@code compose:dify} 或 {@code container:redis-cache}
 */
public record ApplicationKey(String value) {

    /** Compose 项目形态的前缀。 */
    private static final String COMPOSE_PREFIX = "compose:";

    /** 独立容器形态的前缀。 */
    private static final String CONTAINER_PREFIX = "container:";

    /** 最长 320 字符（{@code 03-database-design} §3.1 的列宽）。 */
    private static final int MAX_LENGTH = 320;

    /**
     * 构造并校验。
     *
     * @param value 身份串
     * @throws NexoraException 为空 / 过长 / 缺前缀 / 名字部分不合法
     */
    public ApplicationKey {
        if (value == null || value.isBlank()) {
            throw new NexoraException(ResourceErrorCode.RESOURCE_UNSAFE_NAME, "应用身份不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_UNSAFE_NAME,
                    "应用身份不能超过 " + MAX_LENGTH + " 个字符");
        }
        boolean compose = trimmed.startsWith(COMPOSE_PREFIX);
        boolean container = trimmed.startsWith(CONTAINER_PREFIX);
        if (!compose && !container) {
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_UNSAFE_NAME,
                    "应用身份必须以 " + COMPOSE_PREFIX + " 或 " + CONTAINER_PREFIX + " 开头");
        }
        // ⚠️ 名字部分必须过 Docker 的白名单 —— 它会进命令
        String name = trimmed.substring((compose ? COMPOSE_PREFIX : CONTAINER_PREFIX).length());
        DockerName.require(name, compose ? "Compose 项目名" : "容器名");
        value = trimmed;
    }

    /**
     * 从一个 Compose 项目名构造。
     *
     * @param projectName 项目名
     * @return 身份
     */
    public static ApplicationKey ofCompose(String projectName) {
        return new ApplicationKey(COMPOSE_PREFIX + new ComposeProjectName(projectName).value());
    }

    /**
     * 从一个独立容器名构造。
     *
     * @param containerName 容器名
     * @return 身份
     */
    public static ApplicationKey ofContainer(String containerName) {
        return new ApplicationKey(CONTAINER_PREFIX + new ContainerName(containerName).value());
    }

    /**
     * 是否来自 Compose 项目。
     *
     * @return {@code true} 表示 Compose 项目形态
     */
    public boolean isCompose() {
        return value.startsWith(COMPOSE_PREFIX);
    }

    /**
     * 取名字部分（不含前缀）。
     *
     * @return 项目名或容器名
     */
    public String namePart() {
        int separator = value.indexOf(':');
        return value.substring(separator + 1);
    }

    /**
     * 从任意字符串还原（**用于仓储重建**）。
     *
     * <p>⚠️ 与构造器<strong>走同一条校验</strong> —— 不提供「跳过校验」的入口：
     * 库里的值已经被约束校验过，但「重建时再校验一遍」的代价很小，
     * 而它能抓住「约束放宽了但代码没同步」这类漂移。
     *
     * @param value 身份串
     * @return 身份；格式不合法时为空
     */
    public static Optional<ApplicationKey> parse(String value) {
        try {
            return Optional.of(new ApplicationKey(value));
        } catch (NexoraException ex) {
            return Optional.empty();
        }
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
