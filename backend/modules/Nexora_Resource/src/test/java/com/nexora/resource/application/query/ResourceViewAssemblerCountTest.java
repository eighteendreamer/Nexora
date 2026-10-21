package com.nexora.resource.application.query;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.resource.domain.model.ApplicationKey;
import com.nexora.resource.domain.model.ComposeProjectName;
import com.nexora.resource.domain.model.ContainerId;
import com.nexora.resource.domain.model.ContainerName;
import com.nexora.resource.domain.model.ContainerState;
import com.nexora.resource.domain.model.DiscoveredContainer;
import com.nexora.resource.domain.model.ImageRef;
import com.nexora.resource.domain.model.ResourceApplication;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code TD-8} 的守卫：<b>「容器属于哪个应用」的键规则</b>。
 *
 * <h2>⚠️⚠️ 它钉住什么</h2>
 * <p>规则是 {@code compose:<项目>} / {@code container:<名>}，而 <b>Compose 容器的
 * {@code name} 与 {@code compose_project} 常常同名</b>（如 {@code name=beta}、
 * {@code compose_project=beta}）→ 于是「Compose 容器该匹配 {@code compose:beta} 还是
 * {@code container:beta}」是一个<b>真实歧义</b>。
 *
 * <p>这个歧义曾经在<b>写路径</b>上算错过：SQL 里写成了 {@code OR}，
 * 一个 Compose 容器同时匹配两个键，被挂到了<b>同名的普通容器应用</b>上 ——
 * 且<b>不报错</b>（读路径算出来是「不归属任何应用」）。
 * 当时的回归测试打在 <b>SQL 与物化列</b>上（{@code ResourcePersistenceIntegrationTest}）。
 *
 * <h2>⚠️ 为什么还要在 Java 侧再钉一遍</h2>
 * <p>因为<b>读路径只走本方法</b>（{@link ResourceViewAssembler#countContainers}），
 * 而它此前<b>没有任何测试</b> —— 也就是说「界面上的容器数」这条唯一的实现是裸奔的。
 * 一旦 {@code TD-8} 按「删物化列、Java 成为唯一实现」收尾，SQL 那条测试会消失，
 * 这个歧义就<b>彻底没人守</b>了。所以先把守卫放在将来会活下来的那一侧。
 */
@DisplayName("TD-8：容器归属的键规则（Compose 与普通容器不得互相误匹配）")
class ResourceViewAssemblerCountTest {

    private static final long TENANT = 9_600_990L;

    private static final long SERVER = 7_700_990L;

    /**
     * 造一个 Compose 管理的容器。
     *
     * @param id      容器标识
     * @param name    容器名
     * @param project Compose 项目名
     * @return 容器
     */
    /**
     * 造一个合法的容器标识。
     *
     * <p>⚠️ {@code ContainerId} 要求 **64 位十六进制**（12 位是 docker 未加 {@code --no-trunc}
     * 时的截断值，不保证唯一）—— 夹具必须造合法值，否则测的是校验器而不是被测逻辑。
     *
     * @param seed 末位区分用的十六进制字符
     * @return 64 位十六进制标识
     */
    private static ContainerId id(String seed) {
        return new ContainerId("a".repeat(64 - seed.length()) + seed);
    }

    private static DiscoveredContainer composeContainer(String id, String name, String project) {
        return new DiscoveredContainer(
                id(id), new ContainerName(name), new ImageRef("app:1"),
                ContainerState.RUNNING, "Up 2 days",
                new ComposeProjectName(project), "api", "/opt/" + project, List.of());
    }

    /**
     * 造一个普通容器（非 Compose 管理）。
     *
     * @param id   容器标识
     * @param name 容器名
     * @return 容器
     */
    private static DiscoveredContainer plainContainer(String id, String name) {
        return new DiscoveredContainer(
                id(id), new ContainerName(name), new ImageRef("app:1"),
                ContainerState.RUNNING, "Up 2 days",
                null, null, null, List.of());
    }

    /**
     * 造一个应用。
     *
     * @param appKey 应用身份（{@code compose:<项目>} 或 {@code container:<名>}）
     * @return 应用
     */
    private static ResourceApplication application(String appKey) {
        return new ResourceApplication(
                TENANT, SERVER, ApplicationKey.parse(appKey).orElseThrow(),
                "应用 " + appKey, "unit-test");
    }

    @Test
    @DisplayName("⚠️ 歧义：name=beta 且 compose_project=beta 的容器，只算进 compose:beta")
    void Compose容器不会算进同名普通容器应用() {
        DiscoveredContainer container = composeContainer("c1", "beta", "beta");

        assertThat(ResourceViewAssembler.countContainers(application("compose:beta"), List.of(container)))
                .as("它的键是 compose:beta —— 应该算进去")
                .isEqualTo(1);
        assertThat(ResourceViewAssembler.countContainers(
                        application("container:beta"), List.of(container)))
                .as("⚠️ 算进 container:beta = 归属算错，而它<不报错>（界面数字对不上且没人知道）")
                .isZero();
    }

    @Test
    @DisplayName("普通容器只算进 container:<名>")
    void 普通容器不会算进Compose应用() {
        DiscoveredContainer container = plainContainer("c2", "redis-cache");

        assertThat(ResourceViewAssembler.countContainers(
                        application("container:redis-cache"), List.of(container)))
                .isEqualTo(1);
        assertThat(ResourceViewAssembler.countContainers(
                        application("compose:redis-cache"), List.of(container)))
                .isZero();
    }

    @Test
    @DisplayName("同服务器多个容器：只数键相等的那些")
    void 只数键相等的容器() {
        List<DiscoveredContainer> containers = List.of(
                composeContainer("c1", "beta", "beta"),
                composeContainer("c2", "beta-web", "beta"),
                plainContainer("c3", "beta"),
                plainContainer("c4", "other"));

        assertThat(ResourceViewAssembler.countContainers(application("compose:beta"), containers))
                .as("compose:beta 下有两个服务（beta / beta-web）")
                .isEqualTo(2);
        assertThat(ResourceViewAssembler.countContainers(application("container:beta"), containers))
                .as("只有那个普通容器")
                .isEqualTo(1);
    }
}
