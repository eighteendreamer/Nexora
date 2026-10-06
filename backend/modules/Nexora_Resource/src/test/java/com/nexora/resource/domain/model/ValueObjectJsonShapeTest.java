package com.nexora.resource.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 值对象的 <strong>JSON 形状</strong>守卫（{@code 04-api-contract} §3）。
 *
 * <h2>⚠️⚠️ 为什么这条必须写成测试</h2>
 * <p>Java 的 record <strong>默认序列化成对象</strong> ——
 * 若不加 {@code @JsonValue}，{@code ContainerId} 会变成
 * {@code {"containerId": {"value": "e098…"}}}，而前端期望 {@code {"containerId": "e098…"}}。
 *
 * <p>⚠️ 而它<strong>不会让任何东西失败</strong>：
 * 后端编译通过、接口 200、前端拿到一个对象然后 <code>undefined</code> ——
 * 表现为「表格里那一列是空的」，而排查会从「接口没返回」开始，方向完全错。
 *
 * <p>⚠️ 这与 M10 不同：M10 的响应是<strong>专门的 DTO</strong>（值对象从不直接上线），
 * 而本模块**直接返回领域读模型** —— 因此值对象的序列化形状<strong>就是</strong>接口形状。
 */
class ValueObjectJsonShapeTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    @DisplayName("⚠️ 值对象序列化成**纯字符串**，不是 {value: …} 对象")
    void 值对象是纯字符串() throws Exception {
        assertThat(MAPPER.writeValueAsString(new ContainerId("a".repeat(64))))
                .isEqualTo("\"" + "a".repeat(64) + "\"");
        assertThat(MAPPER.writeValueAsString(new ContainerName("web-1")))
                .isEqualTo("\"web-1\"");
        assertThat(MAPPER.writeValueAsString(new ImageRef("app:1")))
                .isEqualTo("\"app:1\"");
        assertThat(MAPPER.writeValueAsString(new NginxServerName("*.example.com")))
                .isEqualTo("\"*.example.com\"");
        assertThat(MAPPER.writeValueAsString(ApplicationKey.ofCompose("dify")))
                .isEqualTo("\"compose:dify\"");
    }

    @Test
    @DisplayName("⚠️ 容器的 JSON 里 containerId / name / imageRef 都是**字符串**")
    void 容器的字段形状() throws Exception {
        DiscoveredContainer container = new DiscoveredContainer(
                new ContainerId("b".repeat(64)),
                new ContainerName("web-1"),
                new ImageRef("app:1"),
                ContainerState.RUNNING,
                null, null, null, null,
                List.of(new PublishedPort("0.0.0.0", 2222, 22, "tcp", "0.0.0.0:2222->22/tcp")));

        String json = MAPPER.writeValueAsString(container);

        assertThat(json).contains("\"containerId\":\"bbbb");
        assertThat(json).contains("\"name\":\"web-1\"");
        assertThat(json).contains("\"imageRef\":\"app:1\"");
        // ⚠️ state 是**枚举名**（大写），前端按大写匹配
        assertThat(json).contains("\"state\":\"RUNNING\"");
        // ⚠️ 端口是**对象**（它有 5 个分量），不是字符串
        assertThat(json).contains("\"hostPort\":2222");
        assertThat(json).contains("\"containerPort\":22");
        // ⚠️ 绝不应出现嵌套的 value 对象
        assertThat(json).doesNotContain("\"value\":");
    }

    @Test
    @DisplayName("⚠️⚠️ 序列化出的 JSON 形状**恰好**是 record 的分量（派生 getter 不得泄漏）")
    void 派生getter不得泄漏到JSON() throws Exception {
        // ⚠️ 这一条是 2026-10-05 补的，起因是一个**真实的数据静默丢失**：
        //    PublishedPort 的 isExposedOnly() 被 Jackson 当成属性 →
        //    序列化多出 "exposedOnly" → **record 的反序列化不认它** →
        //    仓储 catch 成空列表 → **所有容器的端口列永远是空的**，且不报错。
        //    （由 ResourcePersistenceIntegrationTest#端口的jsonb往返 抓到。）
        DiscoveredContainer container = new DiscoveredContainer(
                new ContainerId("b".repeat(64)),
                new ContainerName("web-1"),
                new ImageRef("app:1"),
                ContainerState.RUNNING,
                "Up 2 days", null, null, null,
                List.of(new PublishedPort("0.0.0.0", 2222, 22, "tcp", "0.0.0.0:2222->22/tcp")));

        assertThat(keysOf(MAPPER.writeValueAsString(container)))
                .as("容器的 JSON 键必须恰好是它的 9 个分量")
                .containsExactlyInAnyOrder(
                        "containerId", "name", "imageRef", "state", "statusText",
                        "composeProject", "composeService", "composeWorkingDir", "publishedPorts");

        String portJson = MAPPER.writeValueAsString(
                new PublishedPort("0.0.0.0", 2222, 22, "tcp", "0.0.0.0:2222->22/tcp"));
        assertThat(keysOf(portJson))
                .as("⚠️ 端口多一个派生字段就会让 jsonb 往返失败")
                .containsExactlyInAnyOrder(
                        "hostIp", "hostPort", "containerPort", "protocol", "rawText");

        assertThat(keysOf(MAPPER.writeValueAsString(
                new ResourceContainerRef(1L, 2L, container))))
                .as("⚠️ name() 是 container.name() 的转发，不该作为独立字段出现")
                .containsExactlyInAnyOrder("rowId", "serverId", "container");
    }

    /**
     * 取一段 JSON 的所有顶层键。
     *
     * @param json JSON 串
     * @return 键集合
     * @throws Exception 解析失败
     */
    private static java.util.Set<String> keysOf(String json) throws Exception {
        java.util.Set<String> keys = new java.util.LinkedHashSet<>();
        MAPPER.readTree(json).fieldNames().forEachRemaining(keys::add);
        return keys;
    }
}
