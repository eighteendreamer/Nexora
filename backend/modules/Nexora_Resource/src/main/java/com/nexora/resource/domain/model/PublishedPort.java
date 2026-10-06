package com.nexora.resource.domain.model;

/**
 * 一个已发布的端口映射（{@code {{.Ports}}} 的解析结果）。
 *
 * <h2>⚠️⚠️ 宿主端口与容器端口<u>都要存</u></h2>
 * <p><strong>实测</strong>（本机）：{@code 0.0.0.0:2222->22/tcp} —— <strong>两者不相等</strong>。
 *
 * <table border="1">
 *   <caption>两个端口各自回答什么问题</caption>
 *   <tr><th>字段</th><th>回答</th></tr>
 *   <tr><td>{@code hostPort}</td><td>「我从外面连哪个端口」—— 用户最常问的</td></tr>
 *   <tr><td>{@code containerPort}</td><td>「容器里的服务监听哪个端口」—— Nginx 的 {@code proxy_pass} 写的是它</td></tr>
 * </table>
 *
 * <p>⚠️ 只存一个会让用户看到「5001」而**不知道从外面连是哪个**。
 *
 * <h2>⚠️ {@code hostPort} 可为 {@code null}（仅暴露、未发布）</h2>
 * <p>{@code Dockerfile} 里 {@code EXPOSE 443} 而没配 {@code -p} 时，
 * {@code docker ps} 的 PORTS 列只有 {@code 443/tcp} —— <strong>没有 {@code ->}</strong>。
 * <p>⚠️ 这是解析器**必须单独处理**的一条（{@code 09-test-plan} 用例 11–20 的 ④）：
 * 若解析器假设「每个条目都有 {@code ->}」，遇到它会抛异常或产出错误结果。
 * <p>⚠️ **本机没有复现过它**（用户的容器都是 exited，PORTS 列为空）——
 * 该形态的依据是**文档**，不是实测（{@code 09-test-plan} §二 已标注）。
 *
 * <h2>⚠️⚠️ 为什么还要存 {@code rawText}</h2>
 * <p><strong>实测</strong>：端口可以是<strong>范围</strong> ——
 * {@code 0.0.0.0:2181-2182->2181-2182/tcp}。
 * <p>而本记录的 {@code hostPort} / {@code containerPort} 是<strong>单个数字</strong> ——
 * 只存「范围里的第一个」会让界面显示成 {@code 2181->2181}，
 * <strong>而那是错的</strong>（真实映射是 2181–2182 两个端口）。
 *
 * <p>因此<strong>同时存原始文本</strong>：
 * <table border="1">
 *   <caption>两个字段各自回答什么</caption>
 *   <tr><th>字段</th><th>用途</th></tr>
 *   <tr><td>{@code hostPort} / {@code containerPort}</td>
 *       <td><strong>机器可读</strong> —— 与 Nginx 的 {@code listen} / {@code proxy_pass} 匹配用</td></tr>
 *   <tr><td>{@code rawText}</td>
 *       <td><strong>给人看</strong> —— 界面显示，**保留范围的原始形态**</td></tr>
 * </table>
 *
 * <p>⚠️ 这与「容器的 {@code state} 与 {@code statusText} 都要存」是**同一处理**：
 * <strong>机器可读的判定依据</strong>与<strong>给人看的原文</strong>各存一份。
 *
 * @param hostIp        宿主 IP（{@code 0.0.0.0} / {@code ::}）；仅暴露未发布时为 {@code null}
 * @param hostPort      宿主端口（**范围时取第一个**）；仅暴露未发布时为 {@code null}
 * @param containerPort 容器端口（**范围时取第一个**）
 * @param protocol      {@code tcp} / {@code udp} / {@code sctp}
 * @param rawText       原始条目文本（**保留范围等形态**，界面显示用）
 */
public record PublishedPort(
        String hostIp, Integer hostPort, int containerPort, String protocol, String rawText) {

    /**
     * 是否是「仅暴露、未发布」。
     *
     * <h2>⚠️⚠️ {@code @JsonIgnore} 是<u>必须</u>的（它曾经造成一次数据静默丢失）</h2>
     * <p>Jackson 会把 {@code isXxx()} 当成一个属性，因此没有这个注解时，
     * 序列化结果里会多出一个 {@code "exposedOnly":false} ——
     * 而 <strong>record 的反序列化不认这个多出来的字段</strong>。
     * <p>后果（<strong>不报错</strong>）：{@code resource_container.published_ports} 的
     * jsonb 往返在反序列化时抛错，而仓储把它 catch 成<strong>空列表</strong> ——
     * 于是<strong>所有容器的端口列在界面上永远是空的</strong>。
     * <p>⚠️ 由 {@code ResourcePersistenceIntegrationTest#端口的jsonb往返} 抓到。
     *
     * <p><strong>判据：进 JSON 的形状必须<u>恰好</u>是 record 的分量</strong> ——
     * 派生出来的 getter 是「给 Java 调用方用的」，不是数据。
     *
     * @return {@code true} 表示没有宿主端口映射
     */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isExposedOnly() {
        return hostPort == null;
    }
}
