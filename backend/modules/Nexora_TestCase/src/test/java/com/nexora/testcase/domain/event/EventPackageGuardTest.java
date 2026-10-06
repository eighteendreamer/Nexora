package com.nexora.testcase.domain.event;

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
 * <p>断言 {@code com.nexora.testcase.domain.event} 下的 {@code public record}
 * <strong>恰好</strong>是 {@code 06-event-contract.md} §2 的那 10 个。
 *
 * <p><strong>为什么必须扫包而不是「断言一个硬编码集合与另一个硬编码集合相等」</strong>
 * （这条纪律来自 M09 自己的踩坑，见 {@code 01-module-design.md} §6.1.1 的前身）：
 * {@code package-info.java} 的事件清单里曾出现
 * <strong>4 个根本不存在的类名</strong>，同时<strong>漏了 4 个真实的</strong>——
 * 而它之所以能一直活着，是因为 <strong>{@code {@link}} 指向不存在的类型
 * 不会让 {@code mvn compile} 失败</strong>，只在 {@code javadoc:javadoc} 里
 * 报一条容易被忽略的警告。
 *
 * <p><strong>通用化</strong>：<em>「编译器会拦住」这个假设，对注释、文档、
 * 字符串里的名字<strong>不成立</strong>。</em>
 * 因此「清单类一致性」（事件清单、权限点清单、路由清单）必须写守卫测试，
 * 断言<strong>真实存在的那些东西</strong>与契约一致。
 *
 * <p>⚠️ <strong>本测试同时守住「刻意不新增的事件」</strong>：
 * {@code TestCaseArchivedEvent} 在契约 §3.2.1 里被<strong>明确拒绝</strong>
 * （归档由 {@code TestCaseStatusChangedEvent} 承载）。
 * 若有人「顺手加一个」，本测试会红——而它若无测试保护，
 * 表现会是「订阅方收到两个事件做同一件事」。
 */
class EventPackageGuardTest {

    /** 契约 §2 规定的事件清单（10 个）。 */
    private static final Set<String> EXPECTED_EVENTS = Set.of(
            "TestCaseCreatedEvent",
            "TestCaseUpdatedEvent",
            "TestCaseStatusChangedEvent",
            "TestCaseStepsReplacedEvent",
            "TestCaseVersionCreatedEvent",
            "TestCaseLinkedEvent",
            "TestCaseAttachmentAddedEvent",
            "TestProjectCreatedEvent",
            "TestSuiteCreatedEvent",
            "TestSuiteMovedEvent");

    @Test
    @DisplayName("domain.event 包下的 public record 恰好是契约里的 10 个")
    void 事件清单与契约一致() {
        Set<String> actual = scanEventRecords();
        assertThat(actual)
                .as("06-event-contract.md §2 规定 10 个事件。"
                        + "多一个是「顺手加的事件」（订阅方会收到重复通知），"
                        + "少一个是「某条业务路径不发事件」——两者都不报错")
                .containsExactlyInAnyOrderElementsOf(EXPECTED_EVENTS);
    }

    @Test
    @DisplayName("刻意不存在的 TestCaseArchivedEvent（契约 §3.2.1 明确拒绝）")
    void 不存在归档专属事件() {
        Set<String> actual = scanEventRecords();
        assertThat(actual)
                .as("契约 §3.2.1：ACTIVE → ARCHIVED 由 TestCaseStatusChangedEvent 承载，"
                        + "**不另发** TestCaseArchivedEvent。"
                        + "若加了它，订阅方会对同一次流转收到两个事件")
                .doesNotContain("TestCaseArchivedEvent");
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
                    .isEqualTo("com.nexora.testcase.domain.event");
        }
    }

    /**
     * 扫描事件包下的<strong>主源根</strong>类（排除 {@code target/test-classes}）。
     *
     * @return 生产代码里的类
     */
    private static List<Class<?>> scanProductionClasses() {
        List<Class<?>> classes = new ArrayList<>();
        for (BeanDefinition definition : scanner().findCandidateComponents(
                "com.nexora.testcase.domain.event")) {
            Class<?> type = loadClass(definition.getBeanClassName());
            if (!isFromTestClasses(type)) {
                classes.add(type);
            }
        }
        return classes;
    }

    /**
     * 判断一个类是否来自测试类路径。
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
     * <p>⚠️ <strong>必须排除测试类路径下的类</strong>：本测试类自己就在
     * {@code com.nexora.testcase.domain.event} 包下（测试源根的包名与主源根一致），
     * 而 {@code findCandidateComponents} 扫的是<strong>整个运行时类路径</strong>
     * ——它会把 {@code target/test-classes} 下的 {@link EventPackageGuardTest}
     * 一起扫进来，于是「每个事件都是 record」会因为<strong>测试类不是 record</strong> 而失败。
     *
     * <p>判据用<strong>代码来源位置</strong>（{@code test-classes}）而不是
     * 「类名以 {@code Test} 结尾」：后者是启发式，任何不叫 {@code *Test} 的
     * 测试辅助类都会漏进来。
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
     * 都作为候选——默认实现只扫带 stereotype 注解的类（{@code @Component} 等），
     * 而事件是普通 record，一个注解都没有。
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
     * 按类名加载类（{@code package-info} 等不可加载的会被跳过）。
     *
     * @param className 类名
     * @return 类
     */
    private static Class<?> loadClass(String className) {
        try {
            return Class.forName(className);
        } catch (ClassNotFoundException ex) {
            throw new IllegalStateException("扫描到的类无法加载：" + className, ex);
        }
    }
}
