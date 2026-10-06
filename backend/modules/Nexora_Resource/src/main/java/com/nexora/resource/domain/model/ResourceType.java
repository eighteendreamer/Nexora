package com.nexora.resource.domain.model;

/**
 * 资源的类型（差异与资源清单的分类）。
 *
 * <h2>⚠️ 与 {@link DiscoveryCommandKey} <u>不是</u>一一对应</h2>
 * <table border="1">
 *   <caption>两者的关系</caption>
 *   <tr><th>DiscoveryCommandKey</th><th>ResourceType</th></tr>
 *   <tr><td>{@code CONTAINERS}</td><td>{@code CONTAINER}</td></tr>
 *   <tr><td>{@code COMPOSE_PROJECTS}</td><td>{@code COMPOSE}</td></tr>
 *   <tr><td>{@code NGINX_SITES}</td><td>{@code NGINX_SITE}</td></tr>
 *   <tr><td>{@code SERVICES} / {@code LISTENING_PORTS}</td>
 *       <td>⚠️ **没有对应的 ResourceType** —— 服务列表与监听端口**不产生资源行**<br>
 *       （端口复用 M10 的 {@code server_port}，见 {@code 00-scope} D6）</td></tr>
 *   <tr><td>{@code PROCESSES}</td><td>⚠️ **没有** —— 进程不落库</td></tr>
 * </table>
 *
 * <p><strong>判据：一个枚举的取值应当对应「用户能看见的资源」，
 * 而不是「我们执行了什么命令」。</strong> 后者是实现细节。
 */
public enum ResourceType {

    /** 容器。 */
    CONTAINER("CONTAINER"),
    /** 镜像。 */
    IMAGE("IMAGE"),
    /** 卷。 */
    VOLUME("VOLUME"),
    /** 网络。 */
    NETWORK("NETWORK"),
    /** Compose 项目（= 应用）。 */
    COMPOSE("COMPOSE"),
    /** Nginx 站点。 */
    NGINX_SITE("NGINX_SITE");

    private final String code;

    ResourceType(String code) {
        this.code = code;
    }

    /**
     * 库层与接口的取值。
     *
     * @return 取值
     */
    public String code() {
        return code;
    }
}
