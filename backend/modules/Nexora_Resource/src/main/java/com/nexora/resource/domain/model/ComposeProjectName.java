package com.nexora.resource.domain.model;

/**
 * Compose 项目名。
 *
 * <p>它会进 {@code docker compose -p <name> …}。
 *
 * <p>⚠️ 它同时是<strong>应用的身份来源</strong>（{@link ApplicationKey} 的 {@code compose:<名>} 形态）。
 *
 * <h2>⚠️ 校验委托给 {@link DockerName} —— <u>不</u>在本类里重写白名单</h2>
 * <p>容器名 / 卷名 / 网络名 / Compose 项目名在 Docker 里遵循<strong>同一条命名规则</strong>，
 * 而它们<strong>都会进命令</strong>。四处各写一遍白名单，
 * <strong>任何一处改错都会让注入防护出现缺口</strong>。
 *
 * <p><strong>判据：同一条规则只能有一个实现</strong>（AGENTS.md 硬约束 ②）。
 * 类型安全由本 record 提供（{@code VolumeName} 不能传给要 {@code NetworkName} 的地方），
 * 规则本身由 {@link DockerName} 提供。
 *
 * @param value 名称
 */
public record ComposeProjectName(String value) {

    /**
     * 构造并校验。
     *
     * @param value 名称
     * @throws com.nexora.core.common.exception.NexoraException 为空 / 超长 / 不匹配白名单
     */
    public ComposeProjectName {
        value = DockerName.require(value, "Compose 项目名");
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
