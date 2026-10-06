package com.nexora.server.domain.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;

/**
 * 事件清单守卫测试（<strong>扫包，不是抄一份名单</strong>）。
 *
 * <p>断言 {@code com.nexora.server.domain.event} 下的 {@code public record}
 * <strong>恰好</strong>是 {@code 06-event-contract.md} §3.1 的那 <strong>7</strong> 个。
 *
 * <h2>⚠️ 为什么必须扫包而不是「断言两个硬编码集合相等」</h2>
 * <p>这条纪律来自 M09 自己的踩坑：{@code package-info.java} 的事件清单里
 * 曾出现 <strong>4 个根本不存在的类名</strong>，同时<strong>漏了 4 个真实的</strong> ——
 * 而它之所以能一直活着，是因为 <strong>{@code {@link}} 指向不存在的类型
 * 不会让 {@code mvn compile} 失败</strong>，只在 {@code javadoc:javadoc} 里报一条警告。
 *
 * <p><strong>通用化</strong>：<em>「编译器会拦住」这个假设，对注释、文档、
 * 字符串里的名字<strong>不成立</strong>。</em>
 *
 * <h2>⚠️ 本模块的清单在编码阶段<u>真的变过</u></h2>
 * <p>设计稿 {@code 06-event-contract.md} §3.1 列了 <strong>6</strong> 个，
 * 而 {@code 02-domain-model.md} §4.4 <strong>要求</strong>
 * 「确认主机密钥变更」发 {@code ServerHostKeyChangedEvent} ——
 * <strong>两份设计文档不一致</strong>。编码时以 {@code 02} 为准补了第 7 个。
 *
 * <p><strong>本测试的价值在这里</strong>：它断言的是<strong>代码里真实存在的类</strong>，
 * 因此下一次「文档说 6 个、代码有 7 个」时，<strong>只有本测试会红</strong>。
 */
class EventPackageGuardTest {

    /** 契约 §3.1 规定的事件清单（**7 个**）。 */
    private static final Set<String> EXPECTED_EVENTS = Set.of(
            "ServerRegisteredEvent",
            "ServerDeletedEvent",
            "ServerOnlineStatusChangedEvent",
            "ServerCredentialRotatedEvent",
            "ServerCommandExecutedEvent",
            "ServerCommandDeniedEvent",
            "ServerHostKeyChangedEvent");

    @Test
    @DisplayName("domain.event 包下的 public record 恰好是契约里的 7 个")
    void 事件清单与契约一致() {
        Set<String> actual = scanEventRecords();

        assertThat(actual)
                .as("06-event-contract.md §3.1 规定 7 个事件。"
                        + "多一个是「顺手加的事件」（订阅方会收到重复通知），"
                        + "少一个是「某条业务路径不发事件」——两者都不报错")
                .containsExactlyInAnyOrderElementsOf(EXPECTED_EVENTS);
    }

    @Test
    @DisplayName("⚠️ 刻意不存在的 ServerPortObservedEvent / ServerMetricCollectedEvent")
    void 不存在高频采集事件() {
        Set<String> actual = scanEventRecords();

        assertThat(actual)
                .as("指标与端口是**观测数据**，按 60s 心跳产生 —— "
                        + "100 台服务器一天 144,000 次。给它们发事件是**无效唤醒**"
                        + "（06-event-contract.md §3.3 的同一判据）")
                .doesNotContain("ServerMetricCollectedEvent")
                .doesNotContain("ServerPortObservedEvent")
                .doesNotContain("ServerHeartbeatEvent");
    }

    @Test
    @DisplayName("每个事件都是 record（不可变、值语义）")
    void 全部是record() {
        for (Class<?> type : scanProductionClasses()) {
            assertThat(type.isRecord())
                    .as("%s 应是 record —— 事件是值，不是实体；"
                            + "用普通类会让「谁改了这个事件对象」成为一个可能的状态", type.getName())
                    .isTrue();
        }
    }

    @Test
    @DisplayName("每个事件都在同一个包下（不散落）")
    void 全部同包() {
        for (Class<?> type : scanProductionClasses()) {
            assertThat(type.getPackageName())
                    .as("事件必须都在 domain.event 下——散落会让「有哪些事件」无从枚举")
                    .isEqualTo("com.nexora.server.domain.event");
        }
    }

    @Test
    @DisplayName("⚠️ 命令事件不含命令全文（§57 的载荷禁令 1）")
    void 命令事件不含命令全文() {
        for (String name : List.of("ServerCommandExecutedEvent", "ServerCommandDeniedEvent")) {
            Class<?> type = loadClass("com.nexora.server.domain.event." + name);
            for (java.lang.reflect.RecordComponent component : type.getRecordComponents()) {
                assertThat(component.getName())
                        .as("%s 不得有 %s 字段 —— 命令里可能含密码（mysql -pXXX），"
                                + "§57 禁止它进事件与审计", name, component.getName())
                        .isNotEqualTo("command")
                        .isNotEqualTo("commandText")
                        .isNotEqualTo("stdout")
                        .isNotEqualTo("stderr");
            }
        }
    }

    @Test
    @DisplayName("⚠️ 凭据轮换事件不含任何凭据材料（§3.2 的载荷禁令 2）")
    void 凭据事件不含凭据材料() {
        Class<?> type = loadClass("com.nexora.server.domain.event.ServerCredentialRotatedEvent");

        // ⚠️ keyVersion **允许**（版本号不是密钥材料）
        Set<String> allowed = Set.of(
                "tenantId", "credentialId", "credentialName",
                "credentialType", "rotationNo", "keyVersion", "occurredAt");
        Set<String> actual = new LinkedHashSet<>();
        for (java.lang.reflect.RecordComponent component : type.getRecordComponents()) {
            actual.add(component.getName());
        }

        assertThat(actual)
                .as("ServerCredentialRotatedEvent 的字段必须**恰好**是这 7 个 —— "
                        + "多一个就是「把凭据材料带进了会被 M05 落审计的事件」，"
                        + "而审计的检索与导出面比凭据表更广")
                .containsExactlyInAnyOrderElementsOf(allowed);
    }

    @Test
    @DisplayName("⚠️ 主机密钥事件**含**指纹（与凭据事件刻意不同）")
    void 主机密钥事件含指纹() {
        Class<?> type = loadClass("com.nexora.server.domain.event.ServerHostKeyChangedEvent");
        Set<String> actual = new LinkedHashSet<>();
        for (java.lang.reflect.RecordComponent component : type.getRecordComponents()) {
            actual.add(component.getName());
        }

        assertThat(actual)
                .as("主机密钥指纹是**公开信息**，且订阅方需要它才能说清「变成了什么」—— "
                        + "不含指纹的告警等于「变了，但我不告诉你变成什么」。"
                        + "判据：载荷是否含某字段，取决于订阅方能否据此做出更好的判断，"
                        + "而不是「它是不是敏感值」的机械规则")
                .contains("newFingerprint", "oldFingerprint");
    }

    /**
     * 扫描事件包下的<strong>主源根</strong>类（排除 {@code target/test-classes}）。
     *
     * @return 生产代码里的类
     */
    private static List<Class<?>> scanProductionClasses() {
        List<Class<?>> classes = new ArrayList<>();
        for (BeanDefinition definition : scanner().findCandidateComponents(
                "com.nexora.server.domain.event")) {
            Class<?> type = loadClass(definition.getBeanClassName());
            if (type != null && !isFromTestClasses(type)) {
                classes.add(type);
            }
        }
        return classes;
    }

    /**
     * 判断一个类是否来自测试类路径。
     *
     * <p>⚠️ 判据用<strong>代码来源位置</strong>（{@code test-classes}）而不是
     * 「类名以 {@code Test} 结尾」：后者是启发式，
     * 任何不叫 {@code *Test} 的测试辅助类都会漏进来。
     *
     * @param type 类
     * @return 来自 {@code target/test-classes} 时返回 {@code true}
     */
    private static boolean isFromTestClasses(Class<?> type) {
        var source = type.getProtectionDomain().getCodeSource();
        if (source == null || source.getLocation() == null) {
            return false;
        }
        return source.getLocation().getPath().replace('\\', '/').contains("test-classes");
    }

    /**
     * 扫描事件包，返回全部 {@code public record} 的简单名。
     *
     * @return 事件类名集合
     */
    private static Set<String> scanEventRecords() {
        Set<String> names = new LinkedHashSet<>();
        for (Class<?> type : scanProductionClasses()) {
            if (type.isRecord() && Modifier.isPublic(type.getModifiers())) {
                names.add(type.getSimpleName());
            }
        }
        return names;
    }

    /**
     * 构造一个「扫所有类」的扫描器。
     *
     * <p>{@code AssignableTypeFilter(Object.class)} 让扫描器把包下的<strong>所有</strong>类
     * 都作为候选 —— 默认实现只扫带 stereotype 注解的类，而事件是普通 record。
     *
     * @return 扫描器
     */
    private static ClassPathScanningCandidateComponentProvider scanner() {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(Object.class));
        return scanner;
    }

    /**
     * 按类名加载类（{@code package-info} 等不可加载的返回 {@code null}）。
     *
     * @param className 类名
     * @return 类，或 {@code null}
     */
    private static Class<?> loadClass(String className) {
        try {
            return Class.forName(className);
        } catch (ClassNotFoundException | LinkageError ex) {
            return null;
        }
    }
}
