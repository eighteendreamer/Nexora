package com.nexora.resource.domain.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 事件契约的<strong>清单一致性守卫</strong>（{@code 06-event-contract.md} §一）。
 *
 * <h2>⚠️⚠️ 为什么「事件清单」必须写成测试</h2>
 * <p>{@code 06-event-contract.md} §一 逐条列出<strong>3 个事件</strong>，
 * 而 Javadoc / 文档里的类名<strong>不参与编译期校验</strong> ——
 * 一个拼错的类名、一个「列了但没实现」的事件，
 * <strong>编译通过、启动成功、单测全绿</strong>。
 *
 * <p>⚠️ <strong>M11 交付时<u>真的</u>是「列了 3 个、实现了 1 个」</strong>：
 * {@code ResourceApplicationLinkedEvent} 与 {@code ResourceOperationExecutedEvent}
 * <strong>根本不存在</strong> —— 而这两个正是「用户的决定」与「谁动了生产容器」
 * 的唯一出口。**本类就是那个缺口的补丁。**
 *
 * <h2>⚠️ 为什么用「扫源码目录」而不是「列一份常量清单」</h2>
 * <p>列常量清单只能断言「我列的那些还在」——
 * 而**新增**第 4 个事件（例如「容器状态变化」，那是本模块<strong>刻意不发</strong>的）
 * 它<strong>发现不了</strong>。
 * <p>扫目录能发现「多了一个」—— 而「多了一个」正是本模块最需要防的方向
 * （{@code 06-event-contract} §2.2 逐条论证了为什么不发状态变化事件）。
 * <p><strong>判据：清单守卫要能发现「多」与「少」两个方向。</strong>
 */
class ResourceEventContractTest {

    /** 事件源码目录（**相对模块根** —— Maven 的工作目录就是模块目录）。 */
    private static final Path EVENT_SOURCE_DIR =
            Path.of("src", "main", "java", "com", "nexora", "resource", "domain", "event");

    /** 契约 §一 逐字列出的 3 个事件。 */
    private static final List<String> CONTRACT_EVENTS = List.of(
            "ResourceDiscoveryCompletedEvent",
            "ResourceApplicationLinkedEvent",
            "ResourceOperationExecutedEvent");

    @Test
    @DisplayName("⚠️⚠️ 恰好 3 个事件类（**多一个也要红** —— 契约 §2.2 论证过为什么不发状态变化事件）")
    void 恰好三个事件类() throws IOException {
        List<String> actual = eventClassNames();

        assertThat(actual)
                .as("事件类清单必须与 06-event-contract.md §一 逐字一致；实际：%s", actual)
                .containsExactlyInAnyOrderElementsOf(CONTRACT_EVENTS);
    }

    @Test
    @DisplayName("⚠️ 三个事件**都真的存在**（不是「文档里列了但没实现」）")
    void 三个事件都存在() {
        assertThat(List.of(
                        ResourceDiscoveryCompletedEvent.class,
                        ResourceApplicationLinkedEvent.class,
                        ResourceOperationExecutedEvent.class))
                .as("⚠️ M11 交付时这里只有 1 个 —— 另外两个是文档里列了、代码里没有")
                .hasSize(3);
    }

    @Test
    @DisplayName("⚠️ 事件载荷的字段与契约逐字一致（字段名错了订阅方会读不到）")
    void 载荷字段与契约一致() {
        assertThat(componentNames(ResourceDiscoveryCompletedEvent.class))
                .containsExactly("tenantId", "serverId", "runId", "status",
                        "changeCounts", "commandFailureCount", "triggeredBy", "occurredAt");

        // ⚠️ 字段名是 `action` 而**不是** `linkSource` —— 后者已被 02-domain-model §3.1 整个去掉
        assertThat(componentNames(ResourceApplicationLinkedEvent.class))
                .containsExactly("tenantId", "serverId", "applicationId", "appKey",
                        "action", "oldProjectId", "newProjectId", "operatedBy", "occurredAt");

        // ⚠️ `containerRowId` 是**可空的 `Long`**（服务器级的 CLEAN 没有容器）——
        //    契约 §3.3 把它写成 `long`，但那与同一张表里的 `CLEAN` 矛盾（已回写）
        assertThat(componentNames(ResourceOperationExecutedEvent.class))
                .containsExactly("tenantId", "serverId", "containerRowId", "containerName",
                        "action", "exitCode", "durationMs", "executedBy", "occurredAt");
        assertThat(ResourceOperationExecutedEvent.class.getRecordComponents()[2].getType())
                .as("⚠️ 服务器级操作（CLEAN）没有容器 —— 强行给 0 会让订阅方以为「容器 0 被清理了」")
                .isEqualTo(Long.class);
    }

    @Test
    @DisplayName("⚠️ 事件不得依赖服务、仓储、应用层（06-event-contract §3.1）")
    void 事件只带基本类型与值对象() {
        for (Class<?> event : List.of(
                ResourceDiscoveryCompletedEvent.class,
                ResourceApplicationLinkedEvent.class,
                ResourceOperationExecutedEvent.class)) {
            for (var component : event.getRecordComponents()) {
                String type = component.getType().getName();
                assertThat(type)
                        .as("%s.%s 的类型不该是 %s —— 事件载荷不是「能查出更多东西的入口」",
                                event.getSimpleName(), component.getName(), type)
                        .doesNotContain(".repository.")
                        .doesNotContain(".application.")
                        .doesNotContain(".adapter.");
            }
        }
    }

    /**
     * 列出事件源码目录下的类名。
     *
     * @return 类名（不含 {@code .java}）
     * @throws IOException 读目录失败
     */
    private static List<String> eventClassNames() throws IOException {
        try (Stream<Path> files = Files.list(EVENT_SOURCE_DIR)) {
            return files
                    .map(path -> path.getFileName().toString())
                    .filter(name -> name.endsWith(".java"))
                    .map(name -> name.substring(0, name.length() - ".java".length()))
                    .sorted()
                    .toList();
        }
    }

    /**
     * 取一个 record 的分量名。
     *
     * @param type 类型
     * @return 分量名（按声明顺序）
     */
    private static List<String> componentNames(Class<?> type) {
        return Arrays.stream(type.getRecordComponents())
                .map(java.lang.reflect.RecordComponent::getName)
                .toList();
    }
}
